package com.jamesward.tailwind4s

/**
 * Whether a [[Design]] accepts a class string, the way Tailwind reads one (a few that Tailwind would refuse get
 * through, and make no CSS; and a value Tailwind takes but its class list doesn't name, like Tailwind 3's
 * `max-w-screen-sm`, is refused): each class is variants (`md:`, `hover:`,
 * `group-hover/item:`, `[&:nth-child(3)]:`), then a utility, `!` at either end for important. A utility is a listed
 * class (`flex`, `bg-red-500`, `w-1/2`), with one of its listed modifiers (`bg-red-500/25`) or an arbitrary one; a
 * functional utility with an arbitrary value (`max-h-[32rem]`, `bg-(--brand)`) or a bare one it takes (`p-37`); or an
 * arbitrary property (`[mask-type:luminance]`).
 */
object Check:

  /** Why a class isn't one, and the closest ones that are. */
  final case class Problem(candidate: String, reason: String, suggestions: List[String]):
    def message: String =
      s"`$candidate` isn't a Tailwind class: $reason" +
        (if suggestions.isEmpty then "" else suggestions.mkString(" (did you mean ", ", ", "?)"))

  /** Every class of `classes` (whitespace-separated) that `design` doesn't accept. */
  def apply(design: Design, classes: String): List[Problem] =
    split(classes).flatMap(c => candidate(design, c).left.toOption)

  /** The classes of a class string. */
  def split(classes: String): List[String] = classes.split("\\s+").iterator.filter(_.nonEmpty).toList

  def candidate(design: Design, raw: String): Either[Problem, Unit] =
    val parts = top(raw, ':')
    if parts.exists(_.isEmpty) then Left(Problem(raw, "a variant or the utility is empty", Nil))
    else
      parts.init.foldLeft[Either[Problem, Unit]](Right(())) ((done, v) => done.flatMap(_ => variant(design, raw, v)))
        .flatMap(_ => utility(design, raw, parts.last))

  private def variant(design: Design, raw: String, v: String): Either[Problem, Unit] =
    if known(design, v) then Right(())
    else Left(Problem(raw, s"there's no variant `$v`", closest(v, design.variants.keys ++ named(design))))

  /** Whether `v` is a variant: `hover`, `min-md`, `group-hover/item`, `data-[open]`, `[&>*]`, `@md`, `nth-3`. */
  private def known(design: Design, v: String): Boolean =
    if bracketed(v) then true
    else
      // a group's or peer's name: `group-hover/item`
      val base = top(v, '/') match
        case b :: _ :: Nil => b
        case _             => v
      design.variants.get(base).exists(_.alone) ||
        design.variants.values.exists: d =>
          val prefix = if d.dash then d.name + "-" else d.name
          base.startsWith(prefix) && base.length > prefix.length && {
            val value = base.drop(prefix.length)
            d.values(value) || (d.arbitrary && arbitrary(value)) || d.open || (d.integers && value.forall(_.isDigit)) ||
              (d.compound && known(design, value))
          }

  /** The variants with their values, for suggestions: `min-md`, `group-hover`. */
  private def named(design: Design): Iterable[String] =
    design.variants.values.flatMap(d => d.values.map(x => if d.dash then s"${d.name}-$x" else d.name + x))

  private def utility(design: Design, raw: String, u: String): Either[Problem, Unit] =
    val plain = if u.startsWith("!") then u.drop(1) else if u.endsWith("!") then u.dropRight(1) else u
    if plain.isEmpty then Left(Problem(raw, "the utility is empty", Nil))
    else if bracketed(plain) then
      if plain.drop(1).dropRight(1).contains(':') then Right(())
      else Left(Problem(raw, "an arbitrary property is `[property:value]`", Nil))
    else if design.classes.contains(plain) then Right(())
    else
      // `w-3/7` is a fraction, `bg-red-500/25` a modifier: the whole is tried as a value first
      val whole = functional(design, raw, plain, None)
      top(plain, '/') match
        case base :: m :: Nil if whole.isLeft =>
          if m.isEmpty then Left(Problem(raw, "the modifier after `/` is empty", Nil))
          else
            design.classes.get(base) match
              case Some(modifiers) =>
                if modifiers(m) || (modifiers.nonEmpty && (arbitrary(m) || number(m))) then Right(())
                else if modifiers.isEmpty then Left(Problem(raw, s"`$base` takes no modifier", Nil))
                else Left(Problem(raw, s"`$base` takes no modifier `/$m`", closest(m, modifiers).map(x => s"$base/$x")))
              case None => functional(design, raw, base, Some(m))
        case _ => whole

  private def functional(design: Design, raw: String, base: String, modifier: Option[String]): Either[Problem, Unit] =
    // longest first: `inset-x-1/3` is `inset-x`'s before `inset`'s
    val roots = design.utilities.keys.filter(r => base.startsWith(r + "-") && base.length > r.length + 1).toList.sortBy(-_.length)
    val takes = roots.exists: root =>
      val value = base.drop(root.length + 1)
      val a = design.utilities(root)
      arbitrary(value) || (a.integers && value.forall(_.isDigit)) || (a.decimals && quarter(value)) ||
        (a.fractions && fraction(value))
    if takes then
      // a modifier on a value Tailwind doesn't list (`bg-[#fff]/50`): one its listed classes take
      modifier.fold(Right(()))(m =>
        val listed = roots.flatMap(r => design.classes.collect { case (c, ms) if c.startsWith(r + "-") && ms.nonEmpty => ms }).headOption
        listed match
          case Some(ms) if ms(m) || arbitrary(m) || number(m) => Right(())
          case Some(_) => Left(Problem(raw, s"`$base` takes no modifier `/$m`", Nil))
          case None    => Left(Problem(raw, s"`$base` takes no modifier", Nil)))
    else
      val reason = roots.headOption.fold(s"there's no utility `$base`")(r => s"`$r` takes no value `${base.drop(r.length + 1)}`")
      val near = roots.headOption.fold(design.classes.keys)(r => design.classes.keys.filter(_.startsWith(r + "-")))
      Left(Problem(raw, reason, closest(base, near)))

  /** `parts` of `s` split at `separator`, outside brackets and parentheses. */
  private def top(s: String, separator: Char): List[String] =
    final case class Split(parts: List[String], current: String, depth: Int)
    val done = s.foldLeft(Split(Nil, "", 0)): (st, ch) =>
      ch match
        case '[' | '('                       => st.copy(current = st.current + ch, depth = st.depth + 1)
        case ']' | ')'                       => st.copy(current = st.current + ch, depth = st.depth - 1)
        case `separator` if st.depth == 0    => st.copy(parts = st.parts :+ st.current, current = "")
        case _                               => st.copy(current = st.current + ch)
    done.parts :+ done.current

  private def bracketed(s: String) = s.length > 2 && s.startsWith("[") && s.endsWith("]")

  private def arbitrary(s: String) = bracketed(s) || (s.length > 2 && s.startsWith("(") && s.endsWith(")"))

  private def number(s: String) = s.nonEmpty && s.toDoubleOption.exists(_ >= 0) && s.forall(c => c.isDigit || c == '.')

  /** A bare decimal value Tailwind takes: a multiple of 0.25 (`p-3.25`; not `p-3.3`). */
  private def quarter(s: String) = number(s) && s.toDoubleOption.exists(d => (d * 4).isWhole)

  private def fraction(s: String) = s.split('/') match
    case Array(a, b) => a.nonEmpty && b.nonEmpty && a.forall(_.isDigit) && b.forall(_.isDigit)
    case _           => false

  /** The `options` nearest `s` by edit distance: at most 3, and only near enough to be a typo. */
  def closest(s: String, options: Iterable[String]): List[String] =
    val limit = math.max(2, s.length / 4)
    options.iterator.map(o => o -> distance(s, o)).filter(_._2 <= limit).toList.sortBy((o, d) => (d, o)).take(3).map(_._1)

  private def distance(a: String, b: String): Int =
    if math.abs(a.length - b.length) > 3 then 99
    else
      val first = (0 to b.length).toVector
      a.indices.foldLeft(first): (previous, i) =>
        b.indices.foldLeft(Vector(i + 1)): (row, j) =>
          row :+ math.min(math.min(row(j) + 1, previous(j + 1) + 1), previous(j) + (if a(i) == b(j) then 0 else 1))
      .last
