package flow

private val mapId = Regex("""(?:^| )map=(\d+)""")
private val keyName = Regex(""" key=([^ ]+)""")
private val operations = setOf("GET","PUT","REMOVE","CLEAR","PUT_ALL","CONTAINSKEY")

fun histories(events: List<Event>): Map<String,List<Event>> {
    val result = linkedMapOf<String,MutableList<Event>>()
    for (event in events) {
        if (event.operation !in operations) continue
        val id = mapId.find(event.data)?.groupValues?.get(1) ?: continue
        val key = keyName.find(event.data)?.groupValues?.get(1) ?: continue
        val label = "Trace ${event.trace} · Map $id · $key"
        result.getOrPut(label) { mutableListOf() }.add(event)
    }
    return result
}

fun observation(event: Event): String = when {
    event.operation == "CLEAR" -> "Контекст очищен"
    event.operation == "GET" && " read=null " in event.data -> "Прочитано null"
    event.operation == "REMOVE" && " old=null " in event.data -> "Удаление вернуло null"
    event.operation == "PUT" && " old=" in event.data && " old=null " !in event.data &&
        " old=*** " !in event.data -> "Значение перезаписано"
    else -> ""
}

fun compareSnapshots(events: List<Event>): List<Event> {
    val previous = mutableMapOf<Pair<String,String>,Map<String,String>>()
    return events.map { event ->
        if (event.operation != "SNAPSHOT" || " vars=" !in event.data) return@map event
        val id = mapId.find(event.data)?.groupValues?.get(1) ?: return@map event
        val scope = event.trace to id
        val raw = event.data.substringAfter(" vars=")
        if (!raw.endsWith(" [end]") || raw.contains("?=")) {
            previous.remove(scope)
            return@map event.copy(data=event.data+" · неполный снимок")
        }
        val current = raw.removeSuffix(" [end]").split(", ").filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        val before = previous.put(scope,current) ?: return@map event
        val changes = (before.keys + current.keys).mapNotNull { name ->
            val old = before[name]
            val new = current[name]
            when {
                old == null -> "+ $name = $new"
                new == null -> "− $name = $old"
                old != new -> "$name = $old → $new"
                else -> null
            }
        }
        event.copy(data=event.data+"\nΔ "+changes.joinToString(", ").ifEmpty { "нет видимых различий" })
    }
}
