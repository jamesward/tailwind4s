import com.jamesward.tailwind4s.tw

// test-only code (a dev server's chrome, say): its classes are checked, and are in Test's stylesheet only
object Dev:
  val chrome: String = tw"bg-lime-500 hover:bg-lime-600"

  // what runs on Test's classpath finds Test's stylesheet: Compile's classes and its own
  @main def devSheet(): Unit =
    val css = scala.io.Source.fromResource("public/tailwind.css").mkString
    assert(css.contains(".bg-lime-500") && css.contains(".bg-red-500"), s"not Test's stylesheet: $css")
