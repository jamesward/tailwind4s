name := "tailwind4s-engine"

scalaVersion := "3.8.4"

// one script that defines `globalThis.tailwind4s` when GraalJS evaluates it
scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule))

publish / skip := true
