import com.jamesward.tailwind4s.tw

object App:
  val card: String = tw"bg-red-500 md:flex hover:underline max-h-[32rem]"
  // a plain class string is used too
  val plain: String = "text-sky-300"

  @main def run(): Unit = println(card)
