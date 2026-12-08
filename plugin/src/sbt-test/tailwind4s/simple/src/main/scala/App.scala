import com.jamesward.tailwind4s.tw

object App:
  val card: String = tw"bg-red-500 md:flex hover:underline max-h-[32rem]"
  // a plain class string is used too
  val plain: String = "text-sky-300"
  // arbitrary values and variants with what splits words elsewhere: a comma, a `>`
  val arbitrary: String = tw"lg:grid-cols-[minmax(0,1fr)_22rem] [&_:not(pre)>code]:text-sky-700"

  @main def run(): Unit = println(card)
