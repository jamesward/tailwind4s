package com.jamesward.tailwind4s.sbt

import com.jamesward.tailwind4s.{Check, Design}
import com.jamesward.tailwind4s.Design.render
import zio.*
import zio.test.*

import java.nio.file.{FileSystems, Files, Path}
import scala.jdk.CollectionConverters.*

/**
 * The engine on the real Tailwind (the test classpath's WebJar): the design it exports, the macro's check of classes
 * against that design agreeing with Tailwind's own verdict, and the CSS it builds.
 */
object EngineSpec extends ZIOSpecDefault:

  private val Input = "@import \"tailwindcss\";\n"

  /** The `tailwindcss` package of the WebJar on the test classpath, extracted. */
  private val tailwind: ZLayer[Any, Throwable, Path] = ZLayer.scoped:
    for
      dir  <- ZIO.acquireRelease(ZIO.attemptBlocking(Files.createTempDirectory("tailwindcss")))(d =>
                ZIO.attemptBlocking(Files.walk(d).iterator.asScala.toList.reverse.foreach(Files.delete)).ignoreLogged)
      url  <- ZIO.attempt(Option(getClass.getClassLoader.getResource("META-INF/resources/webjars/tailwindcss")))
                .someOrFail(IllegalStateException("no tailwindcss WebJar on the test classpath"))
      jar   = Path.of(java.net.URI(url.toString.stripPrefix("jar:").takeWhile(_ != '!')))
      zip  <- ZIO.fromAutoCloseable(ZIO.attemptBlocking(FileSystems.newFileSystem(jar)))
      _    <- ZIO.attemptBlocking:
                // META-INF/resources/webjars/tailwindcss/<version>/…
                val files = Files.walk(zip.getPath("/META-INF/resources/webjars/tailwindcss")).iterator.asScala.filter(Files.isRegularFile(_)).toList
                files.foreach: f =>
                  val out = dir.resolve(f.toString.split('/').drop(6).mkString("/"))
                  Files.createDirectories(out.getParent)
                  Files.copy(f, out)
    yield dir

  private val engine: ZLayer[Path, Throwable, Engine] =
    ZLayer.fromZIO(ZIO.serviceWithZIO[Path](t => ZIO.attemptBlocking(Engine.load(t)).flatMap(e => ZIO.fromEither(e).mapError(IllegalStateException(_)))))

  private val design: ZLayer[Engine & Path, Throwable, Design] =
    ZLayer.fromZIO:
      for
        e <- ZIO.service[Engine]
        t <- ZIO.service[Path]
        d <- ZIO.attemptBlocking(e.design(Input, t)).flatMap(r => ZIO.fromEither(r).mapError(IllegalStateException(_)))
      yield d

  /** Classes Tailwind takes and doesn't: typos, values a utility doesn't take, variants, modifiers, arbitrary ones. */
  private val Corpus = List(
    "flex", "hidden", "bg-red-500", "bg-red-955", "bgg-red-500", "p-37", "p-3.5", "p-3.25", "p-3.3", "-m-4", "-p-4",
    "w-1/2", "w-3/7", "p-1/2", "inset-x-1/3", "z-37", "tracking-37", "font-foo", "text-sm/6", "bg-red-500/25",
    "bg-red-500/33", "bg-red-500/[.05]", "bg-[#fff]/50", "max-h-[32rem]", "mt-(--x)", "w-[calc(100%-2rem)]",
    "[mask-type:luminance]", "!flex", "flex!", "md:flex", "md:hover:bg-red-500/25", "hovr:flex", "hover:", "min-md:flex",
    "min-37:flex", "max-[600px]:flex", "data-active:flex", "data-[open]:flex", "aria-busy:flex", "nth-3:flex",
    "nth-foo:flex", "supports-grid:flex", "group-hover:flex", "group-hovr:flex", "group-hover/item:flex",
    "not-first:flex", "not-foo:flex", "has-[img]:flex", "has-foo:flex", "@md:flex", "@min-md:flex", "@foo:flex",
    "[&:nth-child(3)]:text-red-500", "*:flex", "dark:md:hover:bg-red-500", "border", "border-3", "opacity-33",
  )

  def spec = suite("the engine, on Tailwind's own compiler")(
    test("the design: Tailwind's classes, utilities and variants, and the file it's written to reads back the same") {
      for d <- ZIO.service[Design]
      yield assertTrue(
        d.classes.size > 10000, d.classes("bg-red-500").contains("25"), d.classes("w-1/2").isEmpty,
        // ones Tailwind takes but doesn't list
        d.classes.contains("rounded"), d.classes.contains("break-words"), d.classes.contains("blur"),
        d.utilities("p") == Design.Accepts(integers = true, decimals = true, fractions = false),
        d.utilities("w").fractions, !d.utilities("tracking").integers,
        d.variants("hover").alone, !d.variants("min").alone, d.variants("min").values("md"), d.variants("min").arbitrary,
        d.variants("data").open, d.variants("nth").integers, !d.variants("nth").open, d.variants("group").compound,
        !d.variants("@").dash,
        Design.parse(d.render) == Right(d),
      )
    },
    test("the macro's check takes what Tailwind takes, and refuses what it doesn't (but for a few, which it takes)") {
      for
        e      <- ZIO.service[Engine]
        t      <- ZIO.service[Path]
        d      <- ZIO.service[Design]
        theirs <- ZIO.attemptBlocking(e.accepts(Input, t, Corpus)).flatMap(r => ZIO.fromEither(r).mapError(IllegalStateException(_)))
      yield
        val ours = Corpus.map(c => Check.candidate(d, c).isRight)
        val verdicts = Corpus.zip(ours.zip(theirs))
        val refusedTaken = verdicts.collect { case (c, (false, true)) => c }
        val takenRefused = verdicts.collect { case (c, (true, false)) => c }
        assertTrue(
          // never refuse a class Tailwind takes: that would be a compile error on working code
          refusedTaken.isEmpty,
          // what it takes that Tailwind doesn't, known: a bare value the utility takes for other utilities' sake
          takenRefused.toSet.subsetOf(Set("grid-cols-0")),
          Check.candidate(d, "bg-red-955").left.exists(_.suggestions.contains("bg-red-950")),
          Check.candidate(d, "hovr:flex").left.exists(_.suggestions.contains("hover")),
          Check.candidate(d, "bgg-red-500").left.exists(_.suggestions.contains("bg-red-500")),
        )
    },
    test("every functional utility and variant, with each kind of value: refused only where Tailwind refuses it") {
      for
        e      <- ZIO.service[Engine]
        t      <- ZIO.service[Path]
        d      <- ZIO.service[Design]
        values  = List("37", "3.25", "3.3", "3/7", "[3px]", "(--x)", "zz", "red-500", "red-500/50", "sm")
        utils   = d.utilities.keys.toList.sorted.flatMap(r => values.map(v => s"$r-$v"))
        vars    = d.variants.values.toList.sortBy(_.name).flatMap: v =>
                    val p = if v.dash then s"${v.name}-" else v.name
                    (s"${v.name}:flex" :: List("[x]", "zz", "3", "hover", "md", "data-[x]").map(x => s"$p$x:flex")) ++
                      v.values.toList.sorted.take(3).map(x => s"$p$x:flex")
        // every static utility, and every functional one alone (`rounded`)
        alone   = d.utilities.keys.toList.sorted ++ d.classes.keys.filterNot(_.contains('-')).toList.sorted
        corpus  = utils ++ vars ++ alone
        theirs <- ZIO.attemptBlocking(e.accepts(Input, t, corpus)).flatMap(r => ZIO.fromEither(r).mapError(IllegalStateException(_)))
      yield
        val verdicts = corpus.zip(theirs).map((c, taken) => (c, Check.candidate(d, c).isRight, taken))
        val refusedTaken = verdicts.collect { case (c, false, true) => c }
        val takenRefused = verdicts.collect { case (c, true, false) => c }
        println(s"agreement: ${corpus.size} classes, ${takenRefused.size} taken that Tailwind refuses, e.g. ${takenRefused.take(8).mkString(", ")}")
        // refused though Tailwind takes them: values its class list doesn't name (Tailwind 3's `max-w-screen-*`)
        assertTrue(refusedTaken.forall(_.startsWith("max-w-screen-")), takenRefused.size * 50 < corpus.size)
    },
    test("the CSS: the classes used, and nothing for the other words") {
      for
        e   <- ZIO.service[Engine]
        t   <- ZIO.service[Path]
        css <- ZIO.attemptBlocking(e.build(Input, t, Set("bg-red-500", "md:flex", "max-h-[32rem]", "hello", "world")))
                 .flatMap(r => ZIO.fromEither(r).mapError(IllegalStateException(_)))
      yield assertTrue(css.contains(".bg-red-500"), css.contains(".md\\:flex"), css.contains("max-h-\\[32rem\\]"),
        !css.contains("hello"), !css.contains(".bg-red-400"))
    },
    test("a stylesheet's own theme and imports: a color of its own, from a file it imports") {
      for
        e   <- ZIO.service[Engine]
        t   <- ZIO.service[Path]
        dir <- ZIO.attemptBlocking(Files.createTempDirectory("theme"))
        _   <- ZIO.attemptBlocking(Files.writeString(dir.resolve("brand.css"), "@theme { --color-brand: #123456; }\n"))
        in   = Input + "@import \"./brand.css\";\n"
        d   <- ZIO.attemptBlocking(e.design(in, dir)).flatMap(r => ZIO.fromEither(r).mapError(IllegalStateException(_)))
        css <- ZIO.attemptBlocking(e.build(in, dir, Set("bg-brand"))).flatMap(r => ZIO.fromEither(r).mapError(IllegalStateException(_)))
      yield assertTrue(Check.candidate(d, "bg-brand").isRight, css.contains("#123456"))
    },
  ).provideLayerShared(tailwind >+> engine >+> design) @@ TestAspect.sequential @@ TestAspect.timeout(2.minutes)
