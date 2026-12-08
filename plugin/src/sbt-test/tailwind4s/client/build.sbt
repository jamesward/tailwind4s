// A server and its client (a Scala.js one would be the same): the client's classes are checked, and the server's
// one stylesheet has the CSS of both
scalaVersion := "3.10.1"

lazy val client = (project in file("client"))
  .enablePlugins(Tailwind4sPlugin)
  .settings(
    tailwind4sSource := (LocalRootProject / baseDirectory).value / "server" / "src" / "main" / "tailwind",
    tailwind4sCompile / skip := true,
  )

lazy val server = (project in file("server"))
  .enablePlugins(Tailwind4sPlugin)
  .settings(
    tailwind4sScan += (client / Compile / classDirectory).value,
    tailwind4sScan := tailwind4sScan.dependsOn(client / Compile / compile).value,
  )

InputKey[Unit]("has") := {
  val args = Def.spaceDelimited().parsed
  val css = IO.read(file(args.head))
  args.tail.foreach { c =>
    val no = c.startsWith("!")
    val name = c.stripPrefix("!")
    assert(css.contains(name) != no, s"${args.head}: $name ${if (no) "is" else "isn't"} in the CSS")
  }
}
