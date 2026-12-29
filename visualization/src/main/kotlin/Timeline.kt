package flow

data class Event(val time: String, val thread: String, val trace: String, val span: String,
    val parent: String, val method: String, val operation: String, val data: String) {
    override fun toString() = "$time  #$trace/$span ← $parent  T$thread  $operation  $method  $data"
}

fun events(lines: Sequence<String>): List<Event> = lines.take(30000).mapNotNull { line ->
    val cells = line.split('\t',limit=8)
    if (cells.size != 8) null else Event(cells[0],cells[1],cells[2],cells[3],cells[4],cells[5],cells[6],cells[7])
}.toList()
