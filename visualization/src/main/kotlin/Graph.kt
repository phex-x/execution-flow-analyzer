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
    private val rows = mutableListOf<DefaultMutableTreeNode>()
    private val trunks = mutableListOf<Rectangle>()
    private var graphSize = Dimension()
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
                resizeGraph()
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

    private fun firstRow(y: Int): Int {
        var first = 0
        var last = rows.size
        while (first < last) {
            val middle = (first+last)/2
            if (boxes.getValue(rows[middle]).y + 48 < y) first = middle+1 else last = middle
        }
        return first
    }

    fun visibleRoutes(): List<DefaultMutableTreeNode> = buildList {
        val visible = visibleRect
        val top = (visible.y / scale).toInt()
        val bottom = ((visible.y + visible.height) / scale).toInt()
        for (index in firstRow(top) until rows.size) {
            val node = rows[index]
            if (boxes.getValue(node).y > bottom) break
            if (node.parent === tree.model.root) add(node)
        }
    }

    fun layoutGraph() {
        boxes.clear()
        rows.clear()
        trunks.clear()
        var row = 0
        fun place(node: DefaultMutableTreeNode, depth: Int) {
            val first = row
            if (node !in collapsed) {
                for (child in node.children()) place(child as DefaultMutableTreeNode,depth+1)
            }
            if (first == row) row++
            val y = if (depth <= 1) first*70 else (first+row-1)*35
            val box = Rectangle(24+depth*282,20+y,236,48)
            boxes[node] = box
            rows.add(node)
            if (node !in collapsed && node.childCount > 0) {
                val top = boxes.getValue(node.firstChild as DefaultMutableTreeNode).y + 24
                val bottom = boxes.getValue(node.lastChild as DefaultMutableTreeNode).y + 24
                val start = minOf(top,box.y+24)
                trunks.add(Rectangle(box.x+258,start,1,bottom-start+1))
            }
        }
        place(tree.model.root as DefaultMutableTreeNode,0)
        rows.sortBy { boxes.getValue(it).y }
        graphSize = Dimension(boxes.values.maxOf { it.x }+265,row*70+25)
        resizeGraph()
    }

    private fun resizeGraph() {
        preferredSize = Dimension((graphSize.width*scale).toInt(),(graphSize.height*scale).toInt())
        revalidate()
        repaint()
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val g = graphics.create() as Graphics2D
        g.scale(scale,scale)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        val clip = g.clipBounds
        val edge = Color(120,137,156)
        g.color = edge
        for (line in trunks) {
            if (clip.intersects(line)) g.drawLine(line.x,line.y,line.x,line.y+line.height-1)
        }
        for (index in firstRow(clip.y) until rows.size) {
            val node = rows[index]
            val box = boxes.getValue(node)
            if (box.y > clip.y + clip.height) break
            val y = box.y + 24
            g.color = edge
            if (node.parent != null) {
                g.drawLine(box.x-24,y,box.x,y)
                g.drawLine(box.x-6,y-4,box.x,y)
                g.drawLine(box.x-6,y+4,box.x,y)
            }
            if (!node.isLeaf && node !in collapsed) g.drawLine(box.x+236,y,box.x+258,y)
            if (!clip.intersects(box)) continue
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
            var length = 0
            var limit = caption.length
            while (length < limit) {
                val mid = (length+limit+1)/2
                if (g.fontMetrics.stringWidth(caption.take(mid)) <= box.width-34) length = mid else limit = mid-1
            }
            g.drawString(caption.take(length) + if (length < caption.length) "…" else "",box.x+10,box.y+29)
        }
        g.dispose()
    }
}
