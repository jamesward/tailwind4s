scalaVersion := "3.10.1"

enablePlugins(Tailwind4sPlugin)

scalacOptions ++= Seq("-language:strictEquality", "-deprecation", "-Werror")

// `has <sheet> <text>…`: the compiled stylesheet has each text (`!<text>`: hasn't)
InputKey[Unit]("has") := {
  val args = Def.spaceDelimited().parsed
  val css = IO.read((Compile / resourceManaged).value / "public" / args.head)
  args.tail.foreach { c =>
    val no = c.startsWith("!")
    val name = c.stripPrefix("!")
    assert(css.contains(name) != no, s"${args.head}: $name ${if (no) "is" else "isn't"} in the CSS")
  }
}
