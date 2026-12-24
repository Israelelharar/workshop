package il.elharar.keyboard

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestApp::class)
class SvgTest {
    private fun file(n: String) = javaClass.getResource("/svg/$n.svg")!!.readText()
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(File("build/screenshots/svg").apply { mkdirs() }, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun one(body: String) = Svg.parse("<svg viewBox=\"0 0 10 10\">$body</svg>")!!.bitmap(100)

    @Test fun picturesAreDrawn() {
        val app = RuntimeEnvironment.getApplication()
        for (n in listOf("cat", "shapes")) save(Svg.parse(file(n))!!.bitmap(512) { Draw.weight(app, it) }, n)
        val b = Svg.parse(file("cat"))!!.bitmap(512)
        assertEquals("the corner of a sticker is see-through", 0, b.getPixel(2, 2)); assertEquals(0xFF2B1608.toInt(), b.getPixel(190, 225))
    }

    @Test fun theAnswerMayHaveWordsAround() {
        val s = "Here it is:\n```svg\n<svg viewBox='0 0 10 10'><rect width='10' height='10' fill='red'/></svg>\n```\nEnjoy"
        assertEquals(Color.RED, Svg.parse(s)!!.bitmap(20).getPixel(10, 10))
        assertNull(Svg.parse("no picture")); assertNull(Svg.parse("<svg></svg>")); assertNull(Svg.parse("<svg"))
    }

    @Test fun aCutOrBrokenPictureShowsWhatItHas() {
        assertEquals(Color.RED, Svg.parse("<svg viewBox='0 0 10 10'><rect width='10' height='10' fill='red'/><path d='M0 0L5")!!.bitmap(20).getPixel(10, 10))
        assertEquals(Color.RED, one("<rect width='10' height='10' fill='red'/><path d='M1 1 L oops'/><circle r='x'/><g><unknown/></g>").getPixel(50, 50))
    }

    @Test fun colorsAndUnits() {
        assertEquals(0xFFFF8800.toInt(), Svg.color("#f80")); assertEquals(0x80FF0000.toInt(), Svg.color("#ff000080")); assertEquals(0xFF0000FF.toInt(), Svg.color("hsl(240, 100%, 50%)"))
        assertEquals(0xFFFFFFFF.toInt(), Svg.color("WHITE")); assertNull(Svg.color("none")); assertNull(Svg.color("#12")); assertNull(Svg.color("nonsense"))
        assertEquals(listOf(1.5f, .5f, -3f, 1000f), Svg.nums("1.5.5-3 1e3"))
        assertEquals(Color.BLUE, one("<g fill='blue'><rect x='50%' width='50%' height='100%'/></g>").getPixel(75, 50))
        assertEquals(Color.GREEN, one("<g color='#0f0'><rect width='10' height='10' fill='currentColor'/></g>").getPixel(50, 50))
    }

    /** Pictures come from outside: nothing in them may hang or crash the keyboard. */
    @Test fun hostilePicturesAreHarmless() {
        one("<g id='a'><use href='#a'/><use href='#a'/></g><use href='#a'/>")
        val bomb = StringBuilder("<g id='g0'><rect width='1' height='1'/></g>"); for (i in 1..30) bomb.append("<g id='g$i'><use href='#g${i - 1}'/><use href='#g${i - 1}'/></g>")
        val t = System.currentTimeMillis(); one(bomb.toString()); assertTrue(System.currentTimeMillis() - t < 4000)
        one("<g>".repeat(3000) + "<rect width='5' height='5'/>" + "</g>".repeat(3000))
        one("<linearGradient id='x' href='#y'/><linearGradient id='y' href='#x'/><rect width='9' height='9' fill='url(#x)'/>")
        assertNull(Svg.parse("<!DOCTYPE svg [<!ENTITY a SYSTEM 'file:///etc/passwd'>]><html>&a;</html>"))
        one("<image href='file:///data/x.png' width='9' height='9'/><script>alert(1)</script><foreignObject/>")
        one("<circle cx='1e30' cy='NaN' r='1e30'/><rect width='1e9' height='1e9' stroke='red' stroke-dasharray='0'/><text font-size='1e9'>a</text>")
    }
}
