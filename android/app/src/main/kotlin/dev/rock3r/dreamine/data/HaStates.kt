package dev.rock3r.dreamine.data

import org.json.JSONArray
import org.json.JSONObject

internal class HaStates(private val map: Map<String, JSONObject>) {
    fun exists(id: String): Boolean = map.containsKey(id)

    fun objectFor(id: String): JSONObject? = map[id]

    fun state(id: String): String? {
        val raw = map[id]?.optString("state")?.trim() ?: return null
        return raw.takeIf {
            it.isNotEmpty() &&
                !it.equals("null", ignoreCase = true) &&
                !it.equals("unavailable", ignoreCase = true) &&
                !it.equals("unknown", ignoreCase = true)
        }
    }

    fun attrs(id: String): JSONObject? = map[id]?.optJSONObject("attributes")

    fun isAvailable(id: String): Boolean {
        val raw = map[id]?.optString("state")?.trim() ?: return false
        return raw.isNotEmpty() &&
            !raw.equals("null", ignoreCase = true) &&
            !raw.equals("unavailable", ignoreCase = true)
    }

    fun friendlyName(id: String): String? =
        attrs(id)?.optString("friendly_name")?.trim()?.takeIf { it.isNotEmpty() }

    internal fun options(id: String): List<String> {
        if (state(id) == null) return emptyList()
        val arr = attrs(id)?.optJSONArray("options") ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optString(i).trim()
            if (item.isNotEmpty() && !item.equals("null", ignoreCase = true)) {
                out += item
            }
        }
        if (out.size == 1 && out[0].equals("unavailable", ignoreCase = true)) {
            return emptyList()
        }
        return out
    }

    companion object {
        fun parse(statesJson: String): HaStates {
            val map = HashMap<String, JSONObject>()
            val arr = JSONArray(statesJson)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("entity_id").trim()
                if (id.isNotEmpty()) map[id] = o
            }
            return HaStates(map)
        }
    }
}

internal fun haEntitySuffix(entityId: String): String = entityId.substringAfter('.', entityId)
