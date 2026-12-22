// A Scala.js client's linked script, made a resource of the server: from a clean build, through the aggregate's
// `test`, the classes only the script uses are in the server's stylesheet (they weren't: the resource listing the scan
// took was made before the link wrote the script)
scalaVersion := "3.10.1"

lazy val client = (project in file("client"))
  .enablePlugins(ScalaJSPlugin)
  .settings(
    scalaJSUseMainModuleInitializer := true,
    Compile / fullLinkJS / scalaJSLinkerOutputDirectory := target.value / "linked" / "public",
  )

lazy val root = (project in file("."))
  .enablePlugins(Tailwind4sPlugin)
  .aggregate(client)
  .settings(
    Compile / unmanagedResourceDirectories += (client / Compile / fullLinkJS / scalaJSLinkerOutputDirectory).value.getParentFile,
    Compile / unmanagedResources := (Compile / unmanagedResources).dependsOn(client / Compile / fullLinkJS).value,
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
