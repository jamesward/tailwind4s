package com.jamesward.tailwind4s.engine

import scala.scalajs.js
import scala.scalajs.js.annotation.JSGlobal
import scala.scalajs.js.|

/** Tailwind's compiler (`dist/lib.js` of the `tailwindcss` package), as the plugin loads it: `globalThis.__tw`. */
@js.native
@JSGlobal("__tw")
object Tailwind extends js.Object:
  def compile(input: String, options: Options): js.Promise[Compiled] = js.native
  def __unstable__loadDesignSystem(input: String, options: Options): js.Promise[DesignSystem] = js.native

trait Options extends js.Object:
  val base: String
  val loadStylesheet: js.Function2[String, String, js.Promise[Stylesheet]]
  val loadModule: js.Function1[String, js.Promise[js.Object]]

trait Stylesheet extends js.Object:
  val base: String
  val path: String
  val content: String

@js.native
trait Compiled extends js.Object:
  def build(candidates: js.Array[String]): String = js.native

@js.native
trait DesignSystem extends js.Object:
  val utilities: Utilities = js.native
  def candidatesToCss(candidates: js.Array[String]): js.Array[String | Null] = js.native
  def getClassList(): js.Array[js.Tuple2[String, ClassOptions]] = js.native
  def getVariants(): js.Array[VariantEntry] = js.native

@js.native
trait Utilities extends js.Object:
  def keys(kind: String): js.Iterable[String] = js.native

@js.native
trait ClassOptions extends js.Object:
  val modifiers: js.Array[String] = js.native

@js.native
trait VariantEntry extends js.Object:
  val name: String = js.native
  val values: js.Array[String] = js.native
  val hasDash: Boolean = js.native

/** The plugin's reader of stylesheets (`globalThis.__read`, a JVM object): `[base, path, content]` for an import. */
@js.native
@JSGlobal("__read")
object Reader extends js.Object:
  def read(id: String, base: String): js.Array[String] = js.native

/** Where a call's outcome goes (a JVM object): its value, or why it failed. */
@js.native
trait Settlement extends js.Object:
  def value(v: js.Any): Unit = js.native
  def error(reason: String): Unit = js.native
