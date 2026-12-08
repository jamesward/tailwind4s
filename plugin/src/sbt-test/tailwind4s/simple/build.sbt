scalaVersion := "3.10.1"

enablePlugins(Tailwind4sPlugin)

scalacOptions ++= Seq("-language:strictEquality", "-deprecation", "-Werror")

// `has <sheet> <text>…`: the compiled stylesheet has each text (`!<text>`: hasn't); `testHas`: Test's
def has(dir: File, args: Seq[String]): Unit = {
  val css = IO.read(dir / "public" / args.head)
  args.tail.foreach { c =>
    val no = c.startsWith("!")
    val name = c.stripPrefix("!")
    assert(css.contains(name) != no, s"${args.head}: $name ${if (no) "is" else "isn't"} in the CSS")
  }
}
InputKey[Unit]("has") := has((Compile / resourceManaged).value, Def.spaceDelimited().parsed)
InputKey[Unit]("testHas") := has((Test / resourceManaged).value, Def.spaceDelimited().parsed)
