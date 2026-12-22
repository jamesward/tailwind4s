# AGENTS.md

tailwind4s is type-safe Tailwind CSS 4 for Scala 3: the `tw"…"` macro (`library`, artifact `tailwind4s`) checks
classes against the project's Tailwind theme when they compile, and the sbt 2 plugin (`plugin`, `sbt-tailwind4s`)
gives the macro that theme and compiles the CSS the code uses, with Tailwind's own compiler in GraalJS. README.md is
the user's guide.

## Skills

- Follow the `zen-of-projects` Skill (extract with `./sbta extractSkillsJars` into the gitignored `.kiro/skills/`, and
  read the relevant ones before working); this file records only project-specific facts and exceptions.
- For Scala 3 and ZIO code (writing or reviewing it), follow `zen-of-scala`.
- For design, domain modeling, effects and testing strategy, follow `zen-of-james`.

## MCP

MCP server `sbta` (this build's `./sbta --mcp`, configured in `.mcp.json` and `.kiro/settings/mcp.json`, approved in
`.claude/settings.json`): use it for all sbt work: `compile`, `test` (`full` for all), `check` after editing Scala 3
sources, `glob-search` / `inspect` / `symbol-location` for symbols, `sbt-task` for any other command
(`plugin/scripted`). Its tools are deferred in Claude Code: load them with ToolSearch (search `sbta`). If it's
unavailable, say so and use `./sbta <command>`. Logs: `project/target/sbta/mcp.log`.

## Build and test

- Full validation: `./sbta "Test / compile; testFull; plugin/scripted"` (what CI runs). No Docker or paid tests;
  the tests resolve the Tailwind WebJar and GraalJS from Maven Central.
- Modules, each with its own `build.sbt` (the root's has what all share and the projects' topology):
  - `library`: the macro (`Tw`), the check (`Check`) and the design file (`Design`). No dependencies.
  - `engine`: the plugin's calls into Tailwind (`globalThis.tailwind4s`), Scala.js, not published. Its `fullLinkJS`
    output is the plugin's resource `engine.js`. Keep it to `js.Array` and no Scala collections: they add hundreds of
    KB to the script GraalJS parses on every load.
  - `plugin`: the sbt plugin: `Engine` (GraalJS: Tailwind's `dist/lib.js` and `engine.js`), `Candidates` (class files'
    string constants), `Tailwind4sPlugin`.
- Specs: `CheckSpec` (the check on a small design), `CandidatesSpec`, and `EngineSpec`. `EngineSpec` checks the real
  Tailwind (the test classpath's WebJar): the design it exports, the check's agreement with Tailwind's own verdict
  (`candidatesToCss`) on a corpus and on every functional utility and variant with each kind of value, the CSS, and a
  theme of a project's own. The scripted test `plugin/src/sbt-test/tailwind4s/simple` covers the plugin in a real
  sbt: the CSS of the used classes only, a typo failing the compile, a project theme, classes Tailwind takes but
  doesn't list (`rounded`), `run` without the library, and
  test code's classes (checked, and in Test's stylesheet only, which `Test/runMain` finds first). `plugin/src/sbt-test/tailwind4s/generated` covers a Scala.js client's linked script as a resource of the server (sbt-scalajs, from Maven Central): its classes are in the stylesheet from a clean build through an aggregate's `test`. `plugin/src/sbt-test/tailwind4s/client` covers a server
  with a client (a Scala.js one's the same): the client checked against the server's theme without a stylesheet of
  its own (`tailwind4sCompile / skip`), and its classes in the server's stylesheet (`tailwind4sScan`). sbt 2 puts
  every project's output under the root's `target/out/`.
- Tailwind upgrades: bump `Versions.tailwind` (`project/Versions.scala`) and run the full validation. The design comes
  from Tailwind's `__unstable__loadDesignSystem`, an internal API: `EngineSpec` is what catches a change to it.

## How it works (what's not obvious from the code)

- The design goes on the compile classpath (`tailwind4sDesign`: a directory named for its content's hash, holding
  `tailwind4s/design.txt`), where the macro reads it from its own class loader. That's not `-Xmacro-settings`, whose
  `CompilationInfo.XmacroSettings` is experimental in every Scala 3 release so far. The `-Xmacro-settings` scalacOption
  with the directory's name is still added: it makes a changed theme a changed compile option, so zinc checks the
  code again.
- GraalJS runs a promise's jobs when an evaluation ends, not when a host's invocation does, and it doesn't call JVM
  lambdas passed as callbacks. So a call passes a `Settlement` (a JVM object the script calls with how it ended), and
  `Engine.call` runs an empty evaluation after invoking it.
- One `Engine` (a GraalJS context, about 2 s to load) per extracted Tailwind for the sbt session, called one call at a
  time.
- Tailwind's class list (`getClassList`) leaves out some classes it takes: static utilities and functional ones alone,
  legacy names among them (`rounded`, `blur`, `break-words`, `flex-grow`). The engine adds each that `candidatesToCss`
  takes, alone.
- Test gets the design on its own `unmanagedClasspath` (sbt doesn't give it Compile's; its `scalacOptions` are
  Compile's) and its own stylesheet, `Test / tailwind4sCompile`: the Test classes and Compile's `tailwind4sScan`, at
  Compile's target path under `Test / resourceManaged`, which Test's classpath has ahead of Compile's.
- The plugin's task keys are `@transient`: they're files a build adds to (`tailwind4sScan += …`), and sbt 2 refuses
  to cache a `File` result.
- The plugin adds the library as `tailwind4s_3` (not `%%`), so a Scala.js project gets the JVM jar the macro runs
  from; there's no Scala.js artifact.

## Maintenance

`.factory/MAINTENANCE.md`, run by a scheduled routine.

## Exceptions

- `library` is on Scala 3.3 LTS, not the latest Scala, so any Scala 3 project can use the macro.
- `plugin` is sbt 2 only (plain `scripted`, not `+scripted`).
- `plugin` names GraalJS's `js-language` and `truffle-runtime`, which its POM-only `js-community` brings: sbt doesn't
  follow a POM-only dependency's own dependencies.
