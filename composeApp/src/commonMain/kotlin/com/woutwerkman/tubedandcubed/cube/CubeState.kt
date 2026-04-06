package com.woutwerkman.tubedandcubed.cube

data class CubeState(
    val cp: IntArray = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7),
    val co: IntArray = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0),
    val ep: IntArray = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
    val eo: IntArray = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
) {
    fun toFacelets(): IntArray {
        val facelets = IntArray(54)
        // Centers
        for (i in 0..5) facelets[i * 9 + 4] = i

        // Corners
        for (i in 0..7) {
            val perm = cp[i]
            val orient = co[i]
            for (f in 0..2) {
                val faceletIndex = CORNER_FACELETS[i][(f + orient) % 3]
                facelets[faceletIndex] = CORNER_COLORS[perm][f]
            }
        }

        // Edges
        for (i in 0..11) {
            val perm = ep[i]
            val orient = eo[i]
            for (f in 0..1) {
                val faceletIndex = EDGE_FACELETS[i][(f + orient) % 2]
                facelets[faceletIndex] = EDGE_COLORS[perm][f]
            }
        }

        return facelets
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CubeState) return false
        return cp.contentEquals(other.cp) && co.contentEquals(other.co) &&
                ep.contentEquals(other.ep) && eo.contentEquals(other.eo)
    }

    override fun hashCode(): Int {
        var result = cp.contentHashCode()
        result = 31 * result + co.contentHashCode()
        result = 31 * result + ep.contentHashCode()
        result = 31 * result + eo.contentHashCode()
        return result
    }

    companion object {
        val SOLVED = CubeState()

        // Corner facelet positions in the 54-facelet array
        // Face order: U(0-8), R(9-17), F(18-26), D(27-35), L(36-44), B(45-53)
        // Corners: URF, UFL, ULB, UBR, DFR, DLF, DBL, DRB
        val CORNER_FACELETS = arrayOf(
            intArrayOf(8, 9, 20),   // URF
            intArrayOf(6, 18, 38),  // UFL
            intArrayOf(0, 36, 47),  // ULB
            intArrayOf(2, 45, 11),  // UBR
            intArrayOf(29, 26, 15), // DFR
            intArrayOf(27, 44, 24), // DLF
            intArrayOf(33, 53, 42), // DBL
            intArrayOf(35, 17, 51), // DRB
        )

        // Colors of each corner's facelets (face indices)
        val CORNER_COLORS = arrayOf(
            intArrayOf(0, 1, 2), // URF
            intArrayOf(0, 2, 4), // UFL
            intArrayOf(0, 4, 5), // ULB
            intArrayOf(0, 5, 1), // UBR
            intArrayOf(3, 2, 1), // DFR
            intArrayOf(3, 4, 2), // DLF
            intArrayOf(3, 5, 4), // DBL
            intArrayOf(3, 1, 5), // DRB
        )

        // Edge facelet positions
        // Edges: UR, UF, UL, UB, DR, DF, DL, DB, FR, FL, BL, BR
        val EDGE_FACELETS = arrayOf(
            intArrayOf(5, 10),  // UR
            intArrayOf(7, 19),  // UF
            intArrayOf(3, 37),  // UL
            intArrayOf(1, 46),  // UB
            intArrayOf(32, 16), // DR
            intArrayOf(28, 25), // DF
            intArrayOf(30, 43), // DL
            intArrayOf(34, 52), // DB
            intArrayOf(23, 12), // FR
            intArrayOf(21, 41), // FL
            intArrayOf(50, 39), // BL
            intArrayOf(48, 14), // BR
        )

        // Colors of each edge's facelets (face indices)
        val EDGE_COLORS = arrayOf(
            intArrayOf(0, 1), // UR
            intArrayOf(0, 2), // UF
            intArrayOf(0, 4), // UL
            intArrayOf(0, 5), // UB
            intArrayOf(3, 1), // DR
            intArrayOf(3, 2), // DF
            intArrayOf(3, 4), // DL
            intArrayOf(3, 5), // DB
            intArrayOf(2, 1), // FR
            intArrayOf(2, 4), // FL
            intArrayOf(5, 4), // BL
            intArrayOf(5, 1), // BR
        )
    }
}

enum class CubeFace(val notation: String) {
    U("U"), R("R"), F("F"), D("D"), L("L"), B("B");
}

enum class MoveDirection { CW, CCW }

data class CubeMove(
    val face: CubeFace,
    val direction: MoveDirection,
    val timestampMs: Long = 0,
) {
    override fun toString(): String {
        return if (direction == MoveDirection.CW) face.notation else "${face.notation}'"
    }
}

data class CubeHardwareInfo(
    val name: String = "",
    val hwMajor: Int = 0,
    val hwMinor: Int = 0,
    val swMajor: Int = 0,
    val swMinor: Int = 0,
    val gyroSupported: Boolean = false,
) {
    val hwVersion get() = "$hwMajor.$hwMinor"
    val swVersion get() = "$swMajor.$swMinor"
}
