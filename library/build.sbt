name := "tailwind4s"

// Scala 3.3 LTS: any Scala 3 project can use the macro. It has no dependencies.
scalaVersion := "3.3.9"

libraryDependencies ++= Seq(
  "dev.zio" %% "zio-test"     % Versions.zio % Test,
  "dev.zio" %% "zio-test-sbt" % Versions.zio % Test,
)
