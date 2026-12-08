package com.jamesward.tailwind4s

/**
 * What a project's Tailwind theme accepts, as its Tailwind told it (sbt-tailwind4s asks Tailwind's own design system
 * and puts it on the compile classpath as [[Design.Resource]], where the macro reads it): every class it lists with the
 * modifiers each takes, the functional utilities (`bg`, `max-h`, `-m`) and the bare values each accepts, and the
 * variants.
 */
final case class Design(
    classes: Map[String, Set[String]],
    utilities: Map[String, Design.Accepts],
    variants: Map[String, Design.Variant],
) derives CanEqual

object Design:

  /** Where it is on the compile classpath. */
  val Resource = "tailwind4s/design.txt"

  private val Header = "tailwind4s-design\t1"

  /** Which bare values a functional utility takes besides its listed ones: `p-37`, `p-3.25`, `w-3/7`. */
  final case class Accepts(integers: Boolean, decimals: Boolean, fractions: Boolean) derives CanEqual

  /**
   * A variant, as its Tailwind takes it: `alone` (`hover`, `dark`); with one of its `values` (`min-md`); with an
   * `arbitrary` value (`min-[600px]`); with any bare value if `open` (`data-active`), or a number if `integers`
   * (`nth-3`); or, if `compound`, with another variant (`group-hover`, `not-first`). `dash` is whether its value
   * follows a dash (`@md` has none).
   */
  final case class Variant(
      name: String,
      values: Set[String],
      alone: Boolean,
      arbitrary: Boolean,
      open: Boolean,
      integers: Boolean,
      compound: Boolean,
      dash: Boolean,
  ) derives CanEqual

  extension (design: Design)
    /** The file: a header, then a line a modifier set, class, utility and variant, fields tab-separated. */
    def render: String =
      val sets = design.classes.values.toVector.distinct.sortBy(_.toVector.sorted.mkString(" "))
      val index = sets.zipWithIndex.toMap
      def flag(on: Boolean, c: Char) = if on then c.toString else ""
      val lines =
        Vector(Header) ++
          sets.map(s => s"m\t${s.toVector.sorted.mkString(" ")}") ++
          design.classes.toVector.sortBy(_._1).map((name, mods) => s"c\t$name\t${index(mods)}") ++
          design.utilities.toVector.sortBy(_._1).map((root, a) =>
            s"u\t$root\t${flag(a.integers, 'i')}${flag(a.decimals, 'd')}${flag(a.fractions, 'f')}") ++
          design.variants.values.toVector.sortBy(_.name).map(v =>
            s"v\t${v.name}\t${flag(v.alone, 's')}${flag(v.arbitrary, 'a')}${flag(v.open, 'o')}${flag(v.integers, 'i')}${flag(v.compound, 'c')}" +
              s"${flag(v.dash, 'd')}\t${v.values.toVector.sorted.mkString(" ")}")
      lines.mkString("", "\n", "\n")

  /** A design file read back; what isn't one is an error saying which line. */
  def parse(text: String): Either[String, Design] =
    val lines = text.linesIterator.toVector
    if !lines.headOption.contains(Header) then Left(s"not a tailwind4s design file (it should start with `$Header`)")
    else
      final case class Read(sets: Vector[Set[String]], design: Design)
      def words(s: String) = s.split(' ').iterator.filter(_.nonEmpty).toSet
      lines.zipWithIndex.drop(1).filter(_._1.nonEmpty)
        .foldLeft[Either[String, Read]](Right(Read(Vector.empty, Design(Map.empty, Map.empty, Map.empty)))):
          case (Left(e), _) => Left(e)
          case (Right(r), (line, i)) =>
            line.split('\t').toList match
              case "m" :: rest => Right(r.copy(sets = r.sets :+ words(rest.headOption.getOrElse(""))))
              case List("c", name, set) =>
                set.toIntOption.flatMap(r.sets.lift).toRight(s"line ${i + 1}: no modifier set $set")
                  .map(mods => r.copy(design = r.design.copy(classes = r.design.classes.updated(name, mods))))
              case "u" :: root :: flags =>
                val f = flags.headOption.getOrElse("")
                Right(r.copy(design = r.design.copy(utilities =
                  r.design.utilities.updated(root, Accepts(f.contains('i'), f.contains('d'), f.contains('f'))))))
              case "v" :: name :: rest =>
                val f = rest.headOption.getOrElse("")
                val variant = Variant(name, words(rest.drop(1).headOption.getOrElse("")), f.contains('s'), f.contains('a'),
                  f.contains('o'), f.contains('i'), f.contains('c'), f.contains('d'))
                Right(r.copy(design = r.design.copy(variants = r.design.variants.updated(name, variant))))
              case _ => Left(s"line ${i + 1}: not a design line: $line")
        .map(_.design)
