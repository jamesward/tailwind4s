package com.jamesward.tailwind4s.sbt

import zio.*
import zio.test.*

/** The words that may be classes: a compiled class's string constants, split as Tailwind's scanner splits them. */
object CandidatesSpec extends ZIOSpecDefault:

  private val marker = "bg-red-500 md:flex max-h-[32rem]"

  def spec = suite("candidates")(
    test("a class file's string constants, its own among them") {
      for bytes <- ZIO.attemptBlocking(getClass.getResourceAsStream("CandidatesSpec$.class").readAllBytes())
      yield assertTrue(Candidates.constants(bytes).exists(_.contains(marker)))
    },
    test("what isn't a class file is an error, and a cut one too") {
      for bytes <- ZIO.attemptBlocking(getClass.getResourceAsStream("CandidatesSpec$.class").readAllBytes())
      yield assertTrue(
        Candidates.constants("not a class".getBytes).isLeft,
        Candidates.constants(bytes.take(40)).left.exists(_.contains("cut short")),
      )
    },
    test("words: classes with their variants, values and modifiers kept whole, the markup around them split off") {
      assertTrue(
        Candidates.words("""<div class="md:flex bg-red-500/25 max-h-[32rem]">hi</div>""") ==
          Set("div", "class", "md:flex", "bg-red-500/25", "max-h-[32rem]", "hi", "/div"),
      )
    },
    test("words: an arbitrary value or variant kept whole with the separators it has") {
      val found = Candidates.words(
        """<li class="lg:grid-cols-[minmax(0,1fr)_22rem] [&_:not(pre)>code]:bg-red-500 after:content-['*'] [&[data-x=y]]:flex">""")
      assertTrue(
        Set("lg:grid-cols-[minmax(0,1fr)_22rem]", "[&_:not(pre)>code]:bg-red-500", "after:content-['*']",
          "[&[data-x=y]]:flex").subsetOf(found),
      )
    },
    test("words: a string literal's whitespace escapes separate classes, as a script keeps them") {
      val found = Candidates.words("""console.log("text-sky-300 bg-lime-200\n");el.className="p-4\tflex\u0020grid";""")
      assertTrue(Set("text-sky-300", "bg-lime-200", "p-4", "flex", "grid").subsetOf(found))
    },
    test("words: a script's array literal still gives its classes") {
      assertTrue(Set("p-4", "flex").subsetOf(Candidates.words("""cls(["p-4","flex"])""")))
    },
  )
