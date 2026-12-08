// tailwind4s: type-safe Tailwind CSS classes for Scala 3 (`library`, the `tw"…"` macro), and the sbt plugin that
// checks them against the project's Tailwind theme and compiles the CSS they use (`plugin`). Each module's settings
// are in its own build.sbt; these apply to every project.

organization  := "com.jamesward"
homepage      := Some(uri("https://github.com/jamesward/tailwind4s"))
licenses      := List("Apache-2.0" -> uri("https://www.apache.org/licenses/LICENSE-2.0"))
developers    := List(Developer("jamesward", "James Ward", "james@jamesward.com", uri("https://jamesward.com")))
versionScheme := Some("semver-spec")

scalacOptions ++= Seq(
  "-language:strictEquality",
  "-deprecation",
  "-Werror",
)

// SkillsJars: extract agent Skills with `./sbta extractSkillsJars`
skillsJarsOutputDir := Some(file(".kiro/skills"))

libraryDependencies += "com.jamesward" % "skills" % "0.0.31" % Skills

lazy val library = project in file("library")

// The plugin's JavaScript: Scala.js, linked into one script the plugin runs in GraalJS (a resource of the plugin's).
lazy val engine = (project in file("engine"))
  .enablePlugins(ScalaJSPlugin)

lazy val plugin = (project in file("plugin"))
  .enablePlugins(SbtPlugin)
  .dependsOn(library)

lazy val root = (project in file("."))
  .aggregate(library, engine, plugin)
  .settings(publish / skip := true)
