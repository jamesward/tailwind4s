name := "tailwind4s-engine"

scalaVersion := "3.10.1"

// one script that defines `globalThis.tailwind4s` when GraalJS evaluates it
scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule))

publish / skip := true
