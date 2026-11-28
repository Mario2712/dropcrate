package io.github.mario2712.dropcrate.util

import java.util.Locale

/**
 * Natürliche Sortierung (NAV-05): Zahlenblöcke werden numerisch verglichen,
 * also "2_Titel" vor "10_Titel" und "2008_Hulk" vor "2010_Iron Man 2".
 * Groß-/Kleinschreibung wird ignoriert; bei Gleichstand entscheidet der Originalstring.
 */
object NaturalOrderComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        val x = a.lowercase(Locale.ROOT)
        val y = b.lowercase(Locale.ROOT)
        var i = 0
        var j = 0
        while (i < x.length && j < y.length) {
            val cx = x[i]
            val cy = y[j]
            if (cx.isDigit() && cy.isDigit()) {
                val startX = i
                val startY = j
                while (i < x.length && x[i].isDigit()) i++
                while (j < y.length && y[j].isDigit()) j++
                val numX = x.substring(startX, i).trimStart('0')
                val numY = y.substring(startY, j).trimStart('0')
                if (numX.length != numY.length) return numX.length - numY.length
                val cmp = numX.compareTo(numY)
                if (cmp != 0) return cmp
                // Gleicher Zahlenwert: weniger führende Nullen zuerst ("1" vor "01")
                val zeros = (i - startX) - (j - startY)
                if (zeros != 0) return zeros
            } else {
                if (cx != cy) return cx.compareTo(cy)
                i++
                j++
            }
        }
        val rest = (x.length - i) - (y.length - j)
        return if (rest != 0) rest else a.compareTo(b)
    }
}
