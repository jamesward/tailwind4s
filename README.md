# tailwind4s

[![javadocs.dev](https://www.javadocs.dev/com.jamesward/sbt-tailwind4s_sbt2_3/badge.svg)](https://www.javadocs.dev/com.jamesward/sbt-tailwind4s_sbt2_3/latest)

Type-safe [Tailwind CSS](https://tailwindcss.com) 4 for Scala 3: classes written as Tailwind writes them, checked
when the code compiles against the project's own Tailwind theme, and the CSS for just the classes the code uses,
compiled by Tailwind itself in the build. No Node, no Tailwind CLI, nothing compiled in the browser.

```scala
import com.jamesward.tailwind4s.tw

div(`class` := tw"bg-slate-950 hover:bg-slate-900 md:grid-cols-3 max-h-[32rem]", …)
```

A class Tailwind doesn't have is a compile error naming the nearest ones:

```
4 |  val typo: String = tw"bg-red-955"
  |                        ^^^^^^^^^^
  |`bg-red-955` isn't a Tailwind class: `bg` takes no value `red-955` (did you mean bg-red-950, bg-red-50, bg-red-900?)
```

`tw"…"` compiles to the string itself, so nothing of tailwind4s runs, or is needed, at runtime. It works with any HTML
library: zio-http's template2, Scalatags, Laminar, or a plain string.

## Install

sbt 2, in `project/plugins.sbt`:

```scala
addSbtPlugin("com.jamesward" % "sbt-tailwind4s" % "0.0.4")
```

and in the project that has the classes:

```scala
enablePlugins(Tailwind4sPlugin)
```

The plugin adds the `tailwind4s` library (Scala 3.3+; `Provided`: only the compiler needs it) and Tailwind's
`tailwindcss` WebJar.

## Use

1. Write classes with `tw"…"`. It takes literal strings only (no `${…}`), so every class is checked and found.
2. `compile` checks them. `Compile/resources` (and so `run`, `package`, `stage`) compiles the stylesheet into
   `public/tailwind.css` on the classpath: serve it, and link it from the page.
3. To change the theme, add stylesheets to `src/main/tailwind/`. Each `*.css` there not starting with `_` is compiled
   to a stylesheet of the same name. Use the usual Tailwind syntax, such as `@import "tailwindcss";` and `@theme { … }`,
   and `@import "./_partial.css";` for files of your own. Without any, it's Tailwind with its default theme.

```css
/* src/main/tailwind/tailwind.css */
@import "tailwindcss";
@theme {
  --color-brand: #123456;
}
```

Now `tw"bg-brand"` compiles, and its CSS is in `tailwind.css`.

The stylesheet has the CSS for the classes in the compiled code: each `tw"…"`, and plain strings too, which is how
code moves to `tw"…"` a class at a time. It also has the CSS for the classes in text resources (`.html`, `.js`,
`.ts`, `.svg`, …). A word that only looks like a class costs nothing but its CSS.

| Setting | Default | |
| --- | --- | --- |
| `tailwind4sTailwindVersion` | the version this release was tested with | The `tailwindcss` WebJar's version |
| `tailwind4sSource` | `src/main/tailwind` | The stylesheets to compile |
| `tailwind4sTarget` | `Compile / resourceManaged / "public"` | Where they go on the classpath |
| `tailwind4sTheme` | the one stylesheet, or Tailwind's default | The stylesheet `tw"…"` is checked against (set it when there are several) |
| `tailwind4sScan` | the compiled classes, and the text files of `Compile / unmanagedResourceDirectories` (listed when it runs, after what `Compile / unmanagedResources` depends on) | Where the classes are: class directories (their string constants) and text files |
| `tailwind4sCompile / skip` | `false` | `true` checks the classes without compiling a stylesheet (main and Test) |
| `Test / tailwind4sTarget` | `tailwind4sTarget`'s path under `Test / resourceManaged` | Where Test's stylesheets go |

## Test code

Test sources get the same check: `tw"…"` works in `src/test` too, against the same theme. `Test/resources` compiles
Test's own stylesheet, with the classes of the main code and of the test code, into `Test / resourceManaged` at the
same path (`public/tailwind.css` by default). Test's classpath has it ahead of the main one, so what runs there (a dev
server in `src/test`, a browser test) gets the classes of both, while the packaged stylesheet has only the main code's.
Test's `tailwind4sScan` is its own classes and text resources and the main `tailwind4sScan`.

## Scala.js

`tw"…"` works in a Scala.js project as well. The macro runs in the compiler and leaves only the string, so the
plugin adds the library's JVM jar there too, and there's nothing of it to link.

A server that serves a Scala.js client usually wants one stylesheet with the classes of both: the server's pages and
the client's script. Enable the plugin in both projects. Check the client's classes against the server's theme without
compiling a stylesheet there, and add the client's classes to what the server's stylesheet scans:

```scala
lazy val client = (project in file("client"))
  .enablePlugins(ScalaJSPlugin, Tailwind4sPlugin)
  .settings(
    // checked against the server's theme; its CSS is in the server's stylesheet
    tailwind4sSource := (LocalRootProject / baseDirectory).value / "server" / "src" / "main" / "tailwind",
    tailwind4sCompile / skip := true,
  )

lazy val server = (project in file("server"))
  .enablePlugins(Tailwind4sPlugin)
  .settings(
    // the client's classes too: Scala.js compiles class files beside its IR, with the same string constants
    tailwind4sScan += (client / Compile / classDirectory).value,
    tailwind4sScan := tailwind4sScan.dependsOn(client / Compile / compile).value,
  )
```

The scripted test `plugin/src/sbt-test/tailwind4s/client` covers this layout.

The client's linked script works too, for a build that already makes it a resource of the server: the scan reads the
text files of the server's resource directories when it runs, after what `Compile / unmanagedResources` depends on.
Link it for release (`fullLinkJS`), not `fastLinkJS`:

```scala
lazy val server = (project in file("server"))
  .enablePlugins(Tailwind4sPlugin)
  .settings(
    Compile / unmanagedResourceDirectories +=
      (client / Compile / fullLinkJS / scalaJSLinkerOutputDirectory).value.getParentFile,
    Compile / unmanagedResources := (Compile / unmanagedResources).dependsOn(client / Compile / fullLinkJS).value,
  )
```

`plugin/src/sbt-test/tailwind4s/generated` covers it, from a clean build through an aggregate's `test`.

## How it works

- **The compiler is Tailwind's.** Tailwind 4's compiler (`dist/lib.js` in its npm package, here from the WebJar) is
  plain JavaScript. The plugin runs it in [GraalJS](https://www.graalvm.org/javascript/) on sbt's own JVM, so no Node is
  needed. The plugin's own calls into it are Scala.js. Tailwind's Rust parts, its file scanner and its optimizer,
  aren't used: the plugin gives the compiler the classes itself, and the compiler's output is already valid modern
  CSS.
- **The check is Tailwind's design system.** Before compiling, the plugin asks Tailwind what the theme has: every class
  it lists with the modifiers each takes, and what each functional utility and variant accepts (bare numbers,
  fractions, arbitrary values, other variants), probed by asking the compiler. That goes on the compile classpath,
  where the macro reads it. A changed theme means the code is checked again.
- **The classes come from the compiled code.** `tw"…"` is a string constant in the class files. After `compile`, the
  plugin reads the constants of every class file, and Tailwind keeps the words that are classes.

## Limits

- The check matches Tailwind's on every functional utility and variant with each kind of value (`EngineSpec`), with a
  few differences. It lets through some that Tailwind refuses, such as `border-3/7` or `grid-cols-0`, which then make
  no CSS. It refuses the few values Tailwind takes but doesn't list, such as Tailwind 3's `max-w-screen-sm`. For those,
  use a plain string.
- Tailwind's JavaScript plugins (`@plugin`, `@config`) aren't supported. CSS-only additions are.
- The first build of an sbt session spends a few seconds loading GraalJS. Later ones reuse it. The plugin brings GraalJS
  into the build's own classpath, a download of about 60 MB, once.
- sbt 2 only.

## License

Apache 2.0
