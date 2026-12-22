package com.jamesward.tailwind4s.sbt

import com.jamesward.tailwind4s.Design
import com.jamesward.tailwind4s.Design.render
import sbt.*
import sbt.internal.util.MessageOnlyException
import sbt.Keys.*
import sbt.plugins.JvmPlugin

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * tailwind4s in an sbt project: its `tw"…"` classes checked against its Tailwind theme when they compile, and the CSS
 * they use (and its other class strings and text resources use) compiled into its resources. Tailwind is the
 * `tailwindcss` WebJar (`tailwind4sTailwindVersion`), run by its own compiler in GraalJS.
 */
object Tailwind4sPlugin extends AutoPlugin:

  // enabled by a project (`enablePlugins(Tailwind4sPlugin)`): it loads GraalJS, which a project without classes needn't
  override def requires = JvmPlugin

  // the tasks are files a build adds to (`tailwind4sScan += …`), not results to cache
  object autoImport:
    val Tailwind = config("tailwind").hide

    val tailwind4sTailwindVersion = settingKey[String]("The Tailwind version (its tailwindcss WebJar)")
    val tailwind4sSource = settingKey[File]("The stylesheets to compile: each *.css here not starting with _")
    val tailwind4sTarget = settingKey[File]("Where the compiled stylesheets go: a resource directory")
    @transient val tailwind4sTheme = taskKey[File]("The stylesheet whose theme tw\"…\" is checked against")
    @transient val tailwind4sDesign = taskKey[File]("What the theme accepts, for the tw\"…\" macro: a classpath directory")
    @transient val tailwind4sScan = taskKey[Seq[File]]("Where the classes are: compiled classes' directories (their string constants) and text files")
    @transient val tailwind4sCompile = taskKey[Seq[File]]("Compiles the stylesheets for the classes in tailwind4sScan (skip it to only check them)")

  import autoImport.*

  /** The default stylesheet, when the project has none: Tailwind with its default theme. */
  private val DefaultInput = "@import \"tailwindcss\";\n"

  // One engine a Tailwind, for the sbt session: loading one takes seconds, and every compile uses it.
  private val engines = ConcurrentHashMap[Path, Either[String, Engine]]()

  // a load that failed isn't kept: the next build tries again
  private def engine(tailwind: Path): Either[String, Engine] =
    val loaded = engines.computeIfAbsent(tailwind, Engine.load)
    if loaded.isLeft then engines.remove(tailwind)
    loaded

  override def projectConfigurations = Seq(Tailwind)

  override def projectSettings = Seq(
    tailwind4sTailwindVersion := Versions.tailwind,
    libraryDependencies ++= Seq(
      "org.webjars.npm" % "tailwindcss" % tailwind4sTailwindVersion.value % Tailwind,
      // only the compiler needs it: `tw"…"` compiles to its string. Its JVM jar on every platform (Scala.js too): the
      // macro runs in the compiler, and nothing of it is left to link
      "com.jamesward" % "tailwind4s_3" % Versions.tailwind4s % Provided,
    ),
    tailwind4sSource := (Compile / sourceDirectory).value / "tailwind",
    tailwind4sTarget := (Compile / resourceManaged).value / "public",
    tailwind4sTheme := Def.uncached:
      val dir = target.value / "tailwind4s"
      inputs(tailwind4sSource.value) match
        case Seq(one) => one
        case Seq()    => IO.write(dir / "tailwind.css", DefaultInput); dir / "tailwind.css"
        case many     => fail(s"set tailwind4sTheme to one of ${many.mkString(", ")}"),
    tailwind4sDesign := Def.uncached:
      val theme = tailwind4sTheme.value.toPath
      val tailwind = extracted(update.value, target.value / "tailwind4s", tailwind4sTailwindVersion.value, streams.value.log)
      val dir = (target.value / "tailwind4s").toPath
      val text = engine(tailwind).flatMap(_.design(Files.readString(theme, UTF_8), theme.getParent)).map(_.render)
        .fold(e => fail(s"reading the theme $theme failed: $e"), identity)
      // named for its content: a changed theme is another classpath entry and compile option, so the code is checked again
      val out = dir.resolve(s"design-${hash(text)}")
      val file = out.resolve(Design.Resource)
      if !Files.exists(file) then IO.write(file.toFile, text)
      out.toFile,
    Compile / unmanagedClasspath += Def.uncached(designEntry.value),
    // Test's scalacOptions are Compile's, but not its unmanagedClasspath
    Test / unmanagedClasspath += Def.uncached(designEntry.value),
    Compile / scalacOptions += s"-Xmacro-settings:tailwind4s.design=${tailwind4sDesign.value.getName}",
    tailwind4sScan := Def.uncached:
      (Compile / compile).value
      // for what it depends on (`unmanagedResources.dependsOn(link)`); its own list can predate them
      (Compile / unmanagedResources).value
      (Compile / classDirectory).value +: textResources((Compile / unmanagedResourceDirectories).value),
    tailwind4sCompile / skip := false,
    tailwind4sCompile := Def.uncached(sheets(Compile).value),
    Compile / resourceGenerators += tailwind4sCompile.taskValue,
    // Test's stylesheets, in Test's resources, ahead of Compile's on its classpath: what its classes add to Compile's,
    // for what runs there (a dev server, a browser test), and nothing of them in Compile's
    Test / tailwind4sTarget := testTarget.value,
    Test / tailwind4sScan := Def.uncached:
      (Test / compile).value
      (Test / unmanagedResources).value
      ((Test / classDirectory).value +: textResources((Test / unmanagedResourceDirectories).value)) ++
        (Compile / tailwind4sScan).value,
    Test / tailwind4sCompile := Def.uncached(sheets(Test).value),
    Test / resourceGenerators += (Test / tailwind4sCompile).taskValue,
  )

  /** Compile's tailwind4sTarget, under Test's resourceManaged: the same resource path. */
  private def testTarget = Def.setting:
    val main = (Compile / tailwind4sTarget).value
    IO.relativize((Compile / resourceManaged).value, main)
      .fold((Test / resourceManaged).value / main.getName)((Test / resourceManaged).value / _)

  private def designEntry = Def.task:
    Def.uncached:
      Attributed.blank[xsbti.HashedVirtualFileRef](fileConverter.value.toVirtualFile(tailwind4sDesign.value.toPath))

  /** Compiles the stylesheets for `config`'s classes into its `tailwind4sTarget`. */
  private def sheets(config: Configuration) = Def.task:
    Def.uncached:
      if (config / tailwind4sCompile / skip).value then Nil
      else
        val log = streams.value.log
        val tailwind = extracted(update.value, target.value / "tailwind4s", tailwind4sTailwindVersion.value, log)
        val used = candidates((config / tailwind4sScan).value, log)
        val dir = (config / tailwind4sTarget).value
        val sheets = inputs(tailwind4sSource.value) match
          case Seq() => Seq(tailwind4sTheme.value)
          case some  => some
        sheets.map: sheet =>
          val out = dir / sheet.getName
          val css = engine(tailwind).flatMap(_.build(IO.read(sheet), sheet.toPath.getParent, used))
            .fold(e => fail(s"compiling $sheet failed: $e"), identity)
          // written only when it changed, so a watcher doesn't see a change that isn't one
          if !out.exists || IO.read(out) != css then IO.write(out, css)
          out

  /**
   * The text files of resource directories, listed when the scan runs: after what it depends on, so a resource another
   * task writes (a linked Scala.js script) is there. `unmanagedResources`' own list isn't used: sbt 2 makes it in a task
   * of its own, which `unmanagedResources.dependsOn(link)` doesn't order after the link, so from a clean build the
   * script was missing from it and its classes from the stylesheet (jev-llm-c4's CI, 2026-12-22).
   */
  private def textResources(dirs: Seq[File]): Seq[File] =
    dirs.flatMap(dir => (dir ** "*").get().filter(f => f.isFile && TextExtensions(f.ext))).distinct.sorted

  /** The resources whose words may be classes: templates and scripts. */
  private val TextExtensions = Set("html", "htm", "js", "mjs", "ts", "jsx", "tsx", "svg", "vue", "md")

  private def fail(message: String): Nothing = throw MessageOnlyException(s"tailwind4s: $message")

  private def inputs(dir: File): Seq[File] =
    (dir * (GlobFilter("*.css") -- GlobFilter("_*"))).get().sorted

  /**
   * The words of the string constants of the class files in `scan` (a directory's, or one) and of its other files;
   * an unreadable class file is logged.
   */
  private def candidates(scan: Seq[File], log: Logger): Set[String] =
    val (dirs, files) = scan.filter(_.exists).partition(_.isDirectory)
    val classes = dirs.flatMap(d => (d ** "*.class").get()) ++ files.filter(_.ext == "class")
    val fromClasses = classes.flatMap: f =>
      Candidates.constants(IO.readBytes(f)) match
        case Right(strings) => strings.flatMap(Candidates.words)
        case Left(e)        => log.warn(s"tailwind4s: skipped $f: $e"); Nil
    fromClasses.toSet ++ files.filterNot(_.ext == "class").flatMap(t => Candidates.words(IO.read(t)))

  /** The `tailwindcss` package of the WebJar, extracted once a version. */
  private def extracted(report: UpdateReport, dir: File, version: String, log: Logger): Path =
    val out = dir / s"tailwindcss-$version"
    if !(out / "dist" / "lib.js").exists then
      val jar = report.select(configurationFilter(Tailwind.name), moduleFilter(), artifactFilter(`type` = "jar"))
        .find(_.getName.startsWith("tailwindcss-"))
        .getOrElse(fail(s"the tailwindcss $version WebJar wasn't resolved"))
      val prefix = s"META-INF/resources/webjars/tailwindcss/$version/"
      IO.withTemporaryDirectory: tmp =>
        IO.unzip(jar, tmp, sbt.io.NameFilter.fnToNameFilter(_.startsWith(prefix)))
        IO.copyDirectory(tmp / prefix, out)
      log.debug(s"tailwind4s: Tailwind $version in $out")
    out.toPath

  private def hash(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.getBytes(UTF_8)).take(8).map(b => f"$b%02x").mkString
