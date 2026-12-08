package com.jamesward.tailwind4s.sbt

import com.jamesward.tailwind4s.Design
import org.graalvm.polyglot.{Context, HostAccess, Source, Value}

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.concurrent.CompletableFuture
import scala.util.Try

/**
 * Tailwind's own compiler (`dist/lib.js` of its `tailwindcss` package, extracted from the WebJar) and the plugin's
 * calls into it (`engine.js`, linked from the `engine` project's Scala.js), run in GraalJS: no Node, and none of
 * Tailwind's Rust (its file scanner and its optimizer, which the plugin doesn't need: it gives the compiler the classes
 * itself). A stylesheet's `@import "tailwindcss"` (or `tailwindcss/…`) is the package's; any other import is relative
 * to the stylesheet. A context runs one call at a time.
 */
final class Engine private (context: Context):

  /** The CSS of `input` (a stylesheet's text, its imports relative to `base`) for the classes among `candidates`. */
  def build(input: String, base: Path, candidates: Iterable[String]): Either[String, String] =
    call("build", input, base, candidates.toArray).map(_.asString)

  /** Whether Tailwind makes CSS of each of `candidates`, in order: its own verdict. */
  def accepts(input: String, base: Path, candidates: Seq[String]): Either[String, Vector[Boolean]] =
    call("accepts", input, base, candidates.toArray).map(v => (0L until v.getArraySize).map(v.getArrayElement(_).asBoolean).toVector)

  /** What `input`'s Tailwind accepts, probed from its design system. */
  def design(input: String, base: Path): Either[String, Design] =
    call("design", input, base).map: v =>
      def list(x: Value) = (0L until x.getArraySize).map(x.getArrayElement)
      def strings(x: Value) = list(x).map(_.asString).toSet
      def flag(x: Value, name: String) = x.getMember(name).asBoolean
      Design(
        classes = list(v.getMember("classes")).map(c => c.getArrayElement(0).asString -> strings(c.getArrayElement(1))).toMap,
        utilities = list(v.getMember("utilities")).map(u =>
          u.getMember("root").asString -> Design.Accepts(flag(u, "integers"), flag(u, "decimals"), flag(u, "fractions"))).toMap,
        variants = list(v.getMember("variants")).map(x =>
          val name = x.getMember("name").asString
          name -> Design.Variant(name, strings(x.getMember("values")), flag(x, "alone"), flag(x, "arbitrary"), flag(x, "open"),
            flag(x, "integers"), flag(x, "compound"), flag(x, "dash"))).toMap,
      )

  // A call settles in the jobs GraalJS runs when an evaluation ends (not when a host's invocation does): an empty one
  // runs them. Nothing the compiler awaits does I/O of its own (the reader is synchronous), so they're all there.
  private def call(name: String, args: Any*): Either[String, Value] =
    synchronized:
      val settlement = Engine.Settlement()
      Try:
        context.getBindings("js").getMember("tailwind4s").invokeMember(name, (args.map(asGuest) :+ settlement)*)
        context.eval("js", "")
      .toEither.left.map(e => s"tailwind4s.$name failed: ${e.getMessage}")
        .flatMap(_ => Option(settlement.outcome.getNow(null)).toRight(s"tailwind4s.$name didn't settle").flatten)

  private def asGuest(a: Any): Any = a match
    case p: Path => p.toAbsolutePath.toString
    case other   => other

object Engine:

  /** How a call ended, as the engine's script tells it. */
  final class Settlement:
    val outcome: CompletableFuture[Either[String, Value]] = CompletableFuture()
    def value(v: Value): Unit = outcome.complete(Right(v))
    def error(reason: String): Unit = outcome.complete(Left(reason))

  /** A context with Tailwind's compiler (`tailwind`: an extracted `tailwindcss` package) and the plugin's calls. */
  def load(tailwind: Path): Either[String, Engine] =
    // GraalJS warns that it runs without its JIT (sbt's JVM isn't GraalVM): expected here, and its speed is enough
    System.setProperty("polyglotimpl.AttachLibraryFailureAction", "ignore")
    Option(getClass.getResourceAsStream("engine.js")).toRight("engine.js isn't in the plugin's jar").flatMap: in =>
      Try:
        val engine = String(in.readAllBytes(), UTF_8)
        val context = Context.newBuilder("js").allowHostAccess(HostAccess.ALL).option("engine.WarnInterpreterOnly", "false").build()
        context.getBindings("js").putMember("__read", Reader(tailwind))
        val lib = Files.readString(tailwind.resolve("dist/lib.js"), UTF_8)
        context.eval(Source.newBuilder("js", s"var module = {exports: {}}, exports = module.exports;\n$lib\n;globalThis.__tw = module.exports;", "lib.js").build())
        context.eval(Source.newBuilder("js", engine, "engine.js").build())
        Engine(context)
      .toEither.left.map(e => s"loading Tailwind from $tailwind failed: ${e.getMessage}")

  /** A stylesheet the compiler imports: the package's own, or one relative to the importing stylesheet. */
  final class Reader(tailwind: Path):
    def read(id: String, base: String): Array[String] =
      val file =
        if id == "tailwindcss" then tailwind.resolve("index.css")
        else if id.startsWith("tailwindcss/") then tailwind.resolve(id.stripPrefix("tailwindcss/"))
        else Path.of(base).resolve(id)
      Array(file.getParent.toString, file.toString, Files.readString(file, UTF_8))
