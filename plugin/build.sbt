name := "sbt-tailwind4s"

javacOptions ++= Seq("-source", "17", "-target", "17")

libraryDependencies ++= Seq(
  "org.graalvm.polyglot" % "polyglot"        % Versions.graal,
  // what GraalJS's `js-community` POM brings, named: sbt doesn't follow a POM-only dependency's own
  "org.graalvm.js"       % "js-language"     % Versions.graal,
  "org.graalvm.truffle"  % "truffle-runtime" % Versions.graal,
  "dev.zio" %% "zio-test"     % Versions.zio % Test,
  "dev.zio" %% "zio-test-sbt" % Versions.zio % Test,
  // the agreement spec checks the library's validation against Tailwind's own
  "org.webjars.npm" % "tailwindcss" % Versions.tailwind % Test,
)

// what the plugin adds to a project: this release's library, and the Tailwind it was tested with
Compile / sourceGenerators += Def.task {
  val file = (Compile / sourceManaged).value / "com" / "jamesward" / "tailwind4s" / "sbt" / "Versions.scala"
  IO.write(file,
    s"""package com.jamesward.tailwind4s.sbt
       |
       |private[sbt] object Versions:
       |  val tailwind4s: String = "${version.value}"
       |  val tailwind: String   = "${Versions.tailwind}"
       |""".stripMargin)
  Seq(file)
}.taskValue

// the engine's script, linked from Scala.js (`engine`), as a resource the plugin reads
Compile / resourceGenerators += Def.task {
  val linked = (LocalProject("engine") / Compile / fullLinkJSOutput).value
  val out = (Compile / resourceManaged).value / "com" / "jamesward" / "tailwind4s" / "sbt" / "engine.js"
  IO.copyFile(linked / "main.js", out)
  Seq(out)
}.taskValue

scriptedLaunchOpts ++= Seq(s"-Dplugin.version=${version.value}", "-Xmx2g")
scriptedBufferLog := false
scriptedDependencies := scriptedDependencies.dependsOn(LocalProject("library") / publishLocal).value
