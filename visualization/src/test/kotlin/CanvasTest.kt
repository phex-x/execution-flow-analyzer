package flow

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import javax.swing.*
import javax.swing.tree.DefaultMutableTreeNode

class CanvasTest {
    @Test fun viewportLimitsRoutesEvenWhenScrolledHorizontally() {
        SwingUtilities.invokeAndWait {
            val root = DefaultMutableTreeNode("REST")
            repeat(1000) { root.add(DefaultMutableTreeNode("endpoint $it")) }
            val canvas = FlowCanvas(JTree(root))
            val viewport = JViewport().apply {
                view = canvas
                setSize(250,135)
                viewSize = canvas.preferredSize
            }
            assertEquals(listOf("endpoint 0","endpoint 1"),canvas.visibleRoutes().map { it.toString() })
            viewport.viewPosition = java.awt.Point(260,7000)
            assertEquals(listOf("endpoint 100","endpoint 101"),canvas.visibleRoutes().map { it.toString() })
        }
    }

    @Test fun canvasAndOutlineShareSelection() {
        SwingUtilities.invokeAndWait {
            val root = DefaultMutableTreeNode("Controller")
            root.add(DefaultMutableTreeNode("Service"))
            val tree = JTree(root)
            val canvas = FlowCanvas(tree)
            canvas.setSize(650,150)
            val graphics = BufferedImage(650,150,BufferedImage.TYPE_INT_RGB).createGraphics()
            canvas.paint(graphics)
            graphics.dispose()
            val width = canvas.preferredSize.width
            canvas.dispatchEvent(MouseEvent(canvas,MouseEvent.MOUSE_PRESSED,0,0,40,30,40,30,2,false,MouseEvent.BUTTON1))
            assertSame(root,tree.lastSelectedPathComponent)
            assertTrue(canvas.preferredSize.width < width)
        }
    }
}
