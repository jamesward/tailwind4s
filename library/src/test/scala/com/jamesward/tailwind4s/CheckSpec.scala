package com.jamesward.tailwind4s

import com.jamesward.tailwind4s.Design.render
import zio.test.*

/** The check on a small design of a few classes, utilities and variants (the plugin's specs check it on Tailwind's). */
object CheckSpec extends ZIOSpecDefault:

  private val colors = Set("25", "50")

  private val design = Design(
    classes = Map("flex" -> Set.empty, "bg-red-500" -> colors, "bg-red-950" -> colors, "p-4" -> Set.empty, "w-1/2" -> Set.empty),
    utilities = Map(
      "bg" -> Design.Accepts(integers = false, decimals = false, fractions = false),
      "p" -> Design.Accepts(integers = true, decimals = true, fractions = false),
      "w" -> Design.Accepts(integers = true, decimals = true, fractions = true),
    ),
    variants = Map(
      "hover" -> Design.Variant("hover", Set.empty, alone = true, arbitrary = false, open = false, integers = false, compound = false, dash = true),
      "md" -> Design.Variant("md", Set.empty, alone = true, arbitrary = false, open = false, integers = false, compound = false, dash = true),
      "min" -> Design.Variant("min", Set("md"), alone = false, arbitrary = true, open = false, integers = false, compound = false, dash = true),
      "data" -> Design.Variant("data", Set.empty, alone = false, arbitrary = true, open = true, integers = false, compound = false, dash = true),
      "group" -> Design.Variant("group", Set("hover"), alone = false, arbitrary = true, open = false, integers = false, compound = true, dash = true),
      "@" -> Design.Variant("@", Set("md"), alone = false, arbitrary = true, open = false, integers = false, compound = false, dash = false),
    ),
  )

  private def ok(c: String) = Check.candidate(design, c).isRight

  private def problem(c: String) = Check.candidate(design, c).left.toOption

  def spec = suite("the check")(
    test("listed classes, their modifiers, and values a functional utility takes") {
      assertTrue(
        ok("flex"), ok("bg-red-500"), ok("bg-red-500/25"), ok("bg-red-500/[.05]"), ok("bg-red-500/33"),
        ok("p-37"), ok("p-3.25"), !ok("p-3.3"), ok("w-3/7"), !ok("p-1/2"), ok("w-1/2"),
        ok("bg-[#fff]"), ok("bg-(--brand)"), ok("bg-[#fff]/50"), ok("[mask-type:luminance]"), !ok("[nothing]"),
        ok("!flex"), ok("flex!"), !ok("p-4/25"),
      )
    },
    test("variants: alone, with a value, an arbitrary or open one, another variant, a named group, an arbitrary selector") {
      assertTrue(
        ok("hover:flex"), ok("md:hover:flex"), ok("min-md:flex"), !ok("min:flex"), ok("min-[600px]:flex"), !ok("min-lg:flex"),
        ok("data-active:flex"), ok("group-hover:flex"), ok("group-hover/item:flex"), !ok("group-flex:flex"), ok("@md:flex"),
        ok("[&>*]:flex"), !ok("hover:"), !ok(":flex"),
      )
    },
    test("what isn't a class says why, with the nearest ones") {
      assertTrue(
        problem("bg-red-955").exists(p => p.reason == "`bg` takes no value `red-955`" && p.suggestions.contains("bg-red-950")),
        problem("flexx").exists(_.suggestions == List("flex")),
        problem("hovr:flex").exists(p => p.reason == "there's no variant `hovr`" && p.suggestions.contains("hover")),
        problem("bg-red-500/5O").exists(_.suggestions.contains("bg-red-500/50")),
        Check(design, "flex  bg-red-955\nhovr:flex p-4").map(_.candidate) == List("bg-red-955", "hovr:flex"),
        problem("flexx").exists(_.message == "`flexx` isn't a Tailwind class: there's no utility `flexx` (did you mean flex?)"),
      )
    },
    test("the design file reads back as it was written, and what isn't one is an error") {
      assertTrue(
        Design.parse(design.render) == Right(design),
        Design.parse("flex\n").isLeft,
        Design.parse("tailwind4s-design\t1\nc\tflex\t7\n").left.exists(_.startsWith("line 2:")),
      )
    },
  )
