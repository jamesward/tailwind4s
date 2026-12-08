package com.jamesward.tailwind4s.engine

import scala.scalajs.js
import scala.scalajs.js.annotation.{JSExportAll, JSExportTopLevel}

/** What a functional utility takes besides its listed values: `p-37`, `p-3.25`, `w-3/7`. */
trait UtilityOut extends js.Object:
  val root: String
  val integers: Boolean
  val decimals: Boolean
  val fractions: Boolean

/** A variant and what it takes (see the library's `Design.Variant`). */
trait VariantOut extends js.Object:
  val name: String
  val values: js.Array[String]
  val dash: Boolean
  val alone: Boolean
  val arbitrary: Boolean
  val open: Boolean
  val integers: Boolean
  val compound: Boolean

trait DesignOut extends js.Object:
  val classes: js.Array[js.Tuple2[String, js.Array[String]]]
  val utilities: js.Array[UtilityOut]
  val variants: js.Array[VariantOut]

/**
 * The plugin's two calls, in Tailwind's terms (`globalThis.tailwind4s`): a stylesheet's CSS for some classes, and its
 * design. The design probes what each functional utility and variant takes, with the compiler itself as the judge,
 * rather than guessing from the names.
 */
@JSExportTopLevel("tailwind4s")
@JSExportAll
object Engine:

  // JavaScript object literals of typed traits: Scala.js's `new T:` is how they're written
  private def options(from: String): Options = new Options:
    val base = from
    val loadStylesheet = (id: String, at: String) =>
      val read = Reader.read(id, at)
      js.Promise.resolve[Stylesheet](new Stylesheet:
        val base = read(0)
        val path = read(1)
        val content = read(2))
    val loadModule = (id: String) => js.Promise.reject(js.Error("JavaScript plugins aren't supported: " + id))

  // Each call tells `settlement` how it ended: the JVM reads that once GraalJS has run the promise's jobs.
  private def settle[A <: js.Any](p: js.Promise[A], settlement: Settlement): Unit =
    p.`then`[Unit]((v: A) => settlement.value(v), js.defined((e: Any) => settlement.error("" + e))): Unit

  def build(input: String, base: String, candidates: js.Array[String], settlement: Settlement): Unit =
    settle(Tailwind.compile(input, options(base)).`then`[js.Any]((c: Compiled) => c.build(candidates): js.Any), settlement)

  /** Whether Tailwind makes CSS of each candidate: its own verdict. */
  def accepts(input: String, base: String, candidates: js.Array[String], settlement: Settlement): Unit =
    settle(Tailwind.__unstable__loadDesignSystem(input, options(base))
      .`then`[js.Any]((ds: DesignSystem) => ds.candidatesToCss(candidates).map(_ != null): js.Any), settlement)

  def design(input: String, base: String, settlement: Settlement): Unit =
    settle(Tailwind.__unstable__loadDesignSystem(input, options(base)).`then`[js.Any]((ds: DesignSystem) => probe(ds): js.Any), settlement)

  // js.Array only, no Scala collections: they'd add some 300 KB to the script GraalJS parses on every load
  private def probe(ds: DesignSystem): DesignOut =
    def ok(candidates: js.Array[String]): js.Array[Boolean] = ds.candidatesToCss(candidates).map(_ != null)
    val roots = js.Array.from(ds.utilities.keys("functional"))
    val takes = ok(roots.flatMap(r => js.Array(r + "-37", r + "-3.25", r + "-3/7")))
    // Tailwind's class list leaves out some it takes: static utilities and functional ones alone, legacy names among
    // them (`rounded`, `blur`, `break-words`)
    val listed = ds.getClassList()
    val names = js.Dictionary[Boolean]()
    listed.foreach(c => names(c._1) = true)
    val unlisted = js.Array.from(ds.utilities.keys("static")).concat(roots).filter(n => !names.contains(n))
    val alone = ok(unlisted)
    val extra = unlisted.zipWithIndex.filter((_, i) => alone(i)).map((n, _) => js.Tuple2(n, js.Array[String]()))
    val entries = ds.getVariants()
    val tries = ok(entries.flatMap: v =>
      val value = (x: String) => (if v.hasDash then v.name + "-" else v.name) + x + ":flex"
      js.Array(v.name + ":flex", value("[x]"), value("zz"), value("3"), value("hover")))
    new DesignOut:
      val classes = listed.map(c => js.Tuple2(c._1, c._2.modifiers)).concat(extra)
      val utilities = roots.zipWithIndex.map((r, i) =>
        new UtilityOut:
          val root = r
          val integers = takes(3 * i)
          val decimals = takes(3 * i + 1)
          val fractions = takes(3 * i + 2)
      )
      val variants = entries.zipWithIndex.map((v, i) =>
        new VariantOut:
          val name = v.name
          val values = v.values
          val dash = v.hasDash
          val alone = tries(5 * i)
          val arbitrary = tries(5 * i + 1)
          val open = tries(5 * i + 2)
          val integers = tries(5 * i + 3)
          val compound = tries(5 * i + 4)
      )
