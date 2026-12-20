package app.subdeck.core

/**
 * Undo/redo на снимках неизменяемого документа.
 * Правки с одинаковым [coalesceKey], идущие подряд в течение [coalesceMs], склеиваются в один шаг
 * (например, набор текста в одной строке).
 */
class History<T>(initial: T, private val limit: Int = 300, private val coalesceMs: Long = 1500) {
    var current: T = initial
        private set
    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()
    private var lastKey: String? = null
    private var lastTime = 0L

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun commit(value: T, coalesceKey: String? = null, now: Long = System.currentTimeMillis()) {
        if (value == current) return
        val merge = coalesceKey != null && coalesceKey == lastKey && now - lastTime < coalesceMs && undo.isNotEmpty()
        if (!merge) {
            undo.addLast(current)
            if (undo.size > limit) undo.removeFirst()
        }
        redo.clear()
        current = value
        lastKey = coalesceKey
        lastTime = now
    }

    fun undo(): T? {
        val v = undo.removeLastOrNull() ?: return null
        redo.addLast(current)
        current = v
        lastKey = null
        return v
    }

    fun redo(): T? {
        val v = redo.removeLastOrNull() ?: return null
        undo.addLast(current)
        current = v
        lastKey = null
        return v
    }

    fun reset(value: T) {
        undo.clear(); redo.clear(); current = value; lastKey = null
    }

    /** Разрывает склейку: следующая правка станет отдельным шагом. */
    fun breakCoalescing() { lastKey = null }
}
