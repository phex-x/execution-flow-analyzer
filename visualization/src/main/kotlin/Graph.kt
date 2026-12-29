package flow

import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import javax.swing.*
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.TreePath

/** Layout uses the same node instances and selection model as the outline. */
class FlowCanvas(private val tree: JTree) : JPanel() {
    private val boxes = linkedMapOf<DefaultMutableTreeNode, Rectangle>()
    private val collapsed = mutableSetOf<DefaultMutableTreeNode>()
    private var scale = 1.0
    private var drag: Point? = null

    init {
        tree.addPropertyChangeListener("model") { collapsed.clear(); layoutGraph() }
        tree.addTreeSelectionListener {
            val node = tree.lastSelectedPathComponent as? DefaultMutableTreeNode
            if (node != null && node !in boxes) {
                collapsed.removeAll(node.path.toSet())
                layoutGraph()
            }
            boxes[node]?.let { scrollRectToVisible(scaled(it)) }
            repaint()
        }
        val mouse = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                drag = e.locationOnScreen
                val node = boxes.entries.firstOrNull { it.value.contains(e.x / scale, e.y / scale) }?.key ?: return
                tree.selectionPath = TreePath(node.path)
                if (e.clickCount == 2 && !node.isLeaf) {
                    if (!collapsed.add(node)) collapsed.remove(node)
                    layoutGraph()
                }
            }

            override fun mouseDragged(e: MouseEvent) {
                val previous = drag ?: return
                val rect = visibleRect
                rect.translate(previous.x - e.xOnScreen, previous.y - e.yOnScreen)
                drag = e.locationOnScreen
                scrollRectToVisible(rect)
            }

            override fun mouseWheelMoved(e: MouseWheelEvent) {
                val old = scale
                scale = (scale - e.preciseWheelRotation * .10).coerceIn(.35,2.5)
                layoutGraph()
                val rect = visibleRect
                rect.translate((e.x * (scale/old-1)).toInt(), (e.y * (scale/old-1)).toInt())
                scrollRectToVisible(rect)
            }
        }
        addMouseListener(mouse)
        addMouseMotionListener(mouse)
        addMouseWheelListener(mouse)
        layoutGraph()
    }

    private fun scaled(box: Rectangle) = Rectangle((box.x*scale).toInt(),(box.y*scale).toInt(),
        (box.width*scale).toInt(),(box.height*scale).toInt())

    private fun layoutGraph() {
        boxes.clear()
        var row = 0
        fun place(node: DefaultMutableTreeNode, depth: Int) {
            val first = row
            if (node !in collapsed) {
                for (child in node.children()) place(child as DefaultMutableTreeNode,depth+1)
            }
            if (first == row) row++
            boxes[node] = Rectangle(24+depth*282,20+(first+row-1)*35,236,48)
        }
        place(tree.model.root as DefaultMutableTreeNode,0)
        preferredSize = Dimension(((boxes.values.maxOf { it.x }+265)*scale).toInt(),((row*70+25)*scale).toInt())
        revalidate()
        repaint()
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val g = graphics.create() as Graphics2D
        g.scale(scale,scale)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(120,137,156)
        for ((node, box) in boxes) {
            val parent = boxes[node.parent] ?: continue
            val start = parent.x + parent.width
            val middle = start + 22
            val top = parent.y + 24
            val end = box.y + 24
            g.drawPolyline(intArrayOf(start,middle,middle,box.x),intArrayOf(top,top,end,end),4)
            g.fillPolygon(intArrayOf(box.x,box.x-7,box.x-7),intArrayOf(end,end-4,end+4),3)
        }
        for ((node, box) in boxes) {
            if (!g.clipBounds.intersects(box)) continue
            val text = node.toString()
            val color = when {
                "ERROR" in text || "⚠" in text || "Отклонено" in text -> Color(190,64,69)
                "✓" in text || "[ENTER]" in text -> Color(21,143,102)
                "[Service]" in text || "[Controller]" in text -> Color(64,126,207)
                "[Data]" in text || "[Key]" in text -> Color(143,102,197)
                else -> Color(112,132,152)
            }
            g.color = if (tree.lastSelectedPathComponent === node) color else Color(color.red,color.green,color.blue,32)
            g.fillRoundRect(box.x,box.y,box.width,box.height,12,12)
            g.color = color
            g.drawRoundRect(box.x,box.y,box.width,box.height,12,12)
            g.color = if (tree.lastSelectedPathComponent === node) Color.WHITE else foreground
            val caption = (if (node in collapsed) "+ " else "") + text.take(100)
            var length = caption.length
            while (length > 0 && g.fontMetrics.stringWidth(caption.take(length)) > box.width-34) length--
            g.drawString(caption.take(length) + if (length < caption.length) "…" else "",box.x+10,box.y+29)
        }
        g.dispose()
    }
}
