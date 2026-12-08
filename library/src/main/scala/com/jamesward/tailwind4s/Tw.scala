package com.jamesward.tailwind4s

import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import scala.quoted.*
import scala.util.Using

/**
 * `tw"bg-slate-950 hover:bg-slate-900 md:grid-cols-3"`: Tailwind classes, checked when the code compiles against the
 * project's Tailwind theme (a class it doesn't have is a compile error naming the nearest ones), and compiled to the
 * string itself: nothing of this library runs, or is needed, at runtime.
 */
extension (inline context: StringContext)
  inline def tw(inline args: Any*): String = ${ Tw.expand('context, 'args) }

object Tw:

  /**
   * The designs read in this compiler's run, by where they are: the compiler expands every `tw` of a compilation, and
   * reading the file (some 500 KB) for each would be most of the compile.
   */
  private val read = ConcurrentHashMap[String, Either[String, Design]]()

  def expand(context: Expr[StringContext], args: Expr[Seq[Any]])(using Quotes): Expr[String] =
    import quotes.reflect.*
    val text = context match
      case '{ StringContext(${ Varargs(parts) }*) } => parts.map(_.valueOrAbort).toList
      case _ => report.errorAndAbort("tw\"…\" takes a literal string")
    args match
      case Varargs(passed) if passed.nonEmpty =>
        report.errorAndAbort("tw\"…\" takes no ${…}: write each class in it, so it's checked and its CSS is generated")
      case _ => ()
    val classes = text.mkString
    design match
      case Left(e) => report.errorAndAbort(s"tailwind4s: $e")
      case Right(d) =>
        Check(d, classes).foreach(p => report.error(p.message, context))
        Expr(Check.split(classes).mkString(" "))

  // The compiler's macro class loader sees the compile classpath, which the plugin put the design on.
  private def design: Either[String, Design] =
    Option(getClass.getClassLoader.getResource(Design.Resource))
      .toRight(s"no Tailwind design (${Design.Resource}) on the compile classpath: the sbt-tailwind4s plugin puts it there")
      .flatMap: url =>
        read.computeIfAbsent(url.toString, _ =>
          Using(url.openStream())(in => String(in.readAllBytes(), StandardCharsets.UTF_8)).toEither.left.map(_.getMessage)
            .flatMap(Design.parse).left.map(e => s"$url: $e"))
