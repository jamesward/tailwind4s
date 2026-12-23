package com.jamesward.tailwind4s.sbt

import java.io.{ByteArrayInputStream, DataInputStream}
import scala.annotation.tailrec

/**
 * The words that may be Tailwind classes, the way Tailwind's own scanner finds them: every word of the string constants
 * in compiled classes (each `tw"…"` is one, and plain class strings are too) and of text files (templates, scripts).
 * Tailwind keeps the ones that are classes and ignores the rest, so a word that only looks like one costs nothing but
 * its CSS.
 */
object Candidates:

  private val Separators = "[\\s\"'`<>{}=,;]+".r
  private val Separator = "\"'`<>{}=,;".toSet

  /**
   * The words split at the separators, and split at them only outside `[…]` too: an arbitrary value or variant can
   * have them (`grid-cols-[minmax(0,1fr)_1fr]`, `[&>li]:underline`, `content-['*']`). Both, since a `[` of markup or a
   * script (`["p-4","flex"]`) isn't a class's.
   */
  def words(s: String): Set[String] =
    val found = (Separators.split(s).iterator ++ bracketed(s)).toList
    (found.iterator ++ found.iterator.flatMap(unescaped)).filter(w => w.nonEmpty && w.length < 200).toSet

  // A string literal's whitespace escapes (`\n`, `\t`, `\r`, `\u0020`): a script's text keeps them as two or more
  // characters, so `"p-4 flex\n"` has the word `flex\n`. Its parts are words too (an escape is never a class's).
  private val WhitespaceEscape = """\\(?:[nrtfv]|u000[9aAdD]|u0020|x20)""".r

  private def unescaped(word: String): Iterator[String] =
    if word.contains('\\') then WhitespaceEscape.split(word).iterator else Iterator.empty

  private def bracketed(s: String): List[String] =
    @tailrec
    def scan(at: Int, start: Int, depth: Int, found: List[String]): List[String] =
      if at == s.length then s.substring(start) :: found
      else
        val c = s.charAt(at)
        if c.isWhitespace || (depth == 0 && Separator(c)) then scan(at + 1, at + 1, 0, s.substring(start, at) :: found)
        else if c == '[' then scan(at + 1, start, depth + 1, found)
        else if c == ']' && depth > 0 then scan(at + 1, start, depth - 1, found)
        else scan(at + 1, start, depth, found)
    scan(0, 0, 0, Nil)

  /** A class file's UTF-8 constants (JVMS 4.4), the strings among them; an error for what isn't a class file. */
  def constants(bytes: Array[Byte]): Either[String, List[String]] =
    def u1(at: Int) = bytes(at) & 0xff
    def u2(at: Int) = (u1(at) << 8) | u1(at + 1)
    // Modified UTF-8, as the JVM writes it: DataInputStream reads it from the length that precedes it
    def utf(at: Int) = DataInputStream(ByteArrayInputStream(bytes, at, 2 + u2(at))).readUTF()

    // each entry's size by its tag; a long or double takes two slots
    def entry(at: Int): Either[String, (Int, Int)] =
      u1(at) match
        case 1                                  => if at + 3 <= bytes.length then Right((3 + u2(at + 1), 1)) else Left("the constant pool is cut short")
        case 5 | 6                              => Right((9, 2))
        case 3 | 4 | 9 | 10 | 11 | 12 | 17 | 18 => Right((5, 1))
        case 7 | 8 | 16 | 19 | 20               => Right((3, 1))
        case 15                                 => Right((4, 1))
        case tag                                => Left(s"unknown constant pool tag $tag")

    @tailrec
    def pool(slot: Int, count: Int, at: Int, found: List[String]): Either[String, List[String]] =
      if slot >= count then Right(found.reverse)
      else if at >= bytes.length then Left("the constant pool is cut short")
      else
        entry(at) match
          case Left(e)                                       => Left(e)
          case Right((size, _)) if at + size > bytes.length  => Left("the constant pool is cut short")
          case Right((size, slots)) =>
            pool(slot + slots, count, at + size, if u1(at) == 1 then utf(at + 1) :: found else found)

    if bytes.length < 10 || u2(0) != 0xcafe || u2(2) != 0xbabe then Left("not a class file")
    else pool(1, u2(8), 10, Nil)
