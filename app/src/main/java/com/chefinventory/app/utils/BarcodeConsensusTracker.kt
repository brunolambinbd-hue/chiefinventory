package com.chefinventory.app.utils

/**
 * Moteur pur JVM de validation GS1 et de consensus multi-frames pour le lecteur code-barres CameraX.
 *
 * Exige plusieurs lectures concordantes ([requiredConsecutiveReads], par défaut 3) d'un code-barres
 * possédant une clé de contrôle GS1 valide avant de confirmer la détection. Élimine ainsi la quasi-totalité
 * des faux décodages optiques dus aux reflets, plis d'emballage ou flous de bougé.
 */
class BarcodeConsensusTracker(
    val requiredConsecutiveReads: Int = DEFAULT_REQUIRED_READS,
    val maxGapMs: Long = DEFAULT_MAX_GAP_MS,
    val maxBlankFramesToKeepProgress: Int = DEFAULT_MAX_BLANK_FRAMES
) {

    init {
        require(requiredConsecutiveReads >= 1) { "requiredConsecutiveReads must be >= 1" }
        require(maxGapMs > 0L) { "maxGapMs must be > 0" }
        require(maxBlankFramesToKeepProgress >= 0) { "maxBlankFramesToKeepProgress must be >= 0" }
    }

    /**
     * État retourné après analyse d'une image caméra.
     */
    data class ConsensusUpdate(
        val candidateBarcode: String?,
        val currentHits: Int,
        val requiredHits: Int,
        val isConfirmed: Boolean,
        val rejectedInvalidChecksum: Boolean = false
    ) {
        val progressPercent: Int
            get() = ((currentHits.coerceIn(0, requiredHits) * 100) / requiredHits)
    }

    private var currentCandidate: String? = null
    private var currentHits: Int = 0
    private var lastHitTimestampMs: Long = 0L
    private var consecutiveBlankFrames: Int = 0

    /**
     * Réinitialise complètement le suivi de consensus.
     */
    fun reset() {
        currentCandidate = null
        currentHits = 0
        lastHitTimestampMs = 0L
        consecutiveBlankFrames = 0
    }

    /**
     * Soumet la liste des codes-barres bruts détectés dans le cadre viseur pour une image donnée.
     */
    fun onFrame(detectedBarcodes: List<String>, nowMs: Long): ConsensusUpdate {
        if (currentCandidate != null && nowMs - lastHitTimestampMs > maxGapMs) {
            reset()
        }

        val cleanedNonBlank = detectedBarcodes
            .map { extractDigits(it) }
            .filter { it.isNotEmpty() }

        val validCandidates = cleanedNonBlank.filter { isValidGs1Checksum(it) }
        val rejectedInvalid = cleanedNonBlank.isNotEmpty() && validCandidates.isEmpty()

        val selected = selectBestCandidate(validCandidates, currentCandidate)
        if (selected == null) {
            if (currentCandidate != null) {
                consecutiveBlankFrames++
                if (consecutiveBlankFrames > maxBlankFramesToKeepProgress) {
                    reset()
                }
            }
            return ConsensusUpdate(
                candidateBarcode = currentCandidate,
                currentHits = currentHits,
                requiredHits = requiredConsecutiveReads,
                isConfirmed = false,
                rejectedInvalidChecksum = rejectedInvalid
            )
        }

        consecutiveBlankFrames = 0
        if (selected == currentCandidate) {
            currentHits = (currentHits + 1).coerceAtMost(requiredConsecutiveReads)
        } else {
            currentCandidate = selected
            currentHits = 1
        }
        lastHitTimestampMs = nowMs

        return ConsensusUpdate(
            candidateBarcode = currentCandidate,
            currentHits = currentHits,
            requiredHits = requiredConsecutiveReads,
            isConfirmed = currentHits >= requiredConsecutiveReads,
            rejectedInvalidChecksum = false
        )
    }

    companion object {
        const val DEFAULT_REQUIRED_READS = 3
        const val DEFAULT_MAX_GAP_MS = 1500L
        const val DEFAULT_MAX_BLANK_FRAMES = 3

        /**
         * Extrait uniquement les chiffres d'une chaîne code-barres brute.
         */
        fun extractDigits(raw: String): String = buildString(raw.length) {
            for (ch in raw) {
                if (ch in '0'..'9') append(ch)
            }
        }

        /**
         * Vérifie que le centre d'une boîte englobante se situe dans le cadre de visée.
         * Si le cadre n'est pas encore mesuré (dimensions nulles), retourne `true` par sécurité.
         */
        fun isInsideReticle(
            centerX: Int,
            centerY: Int,
            reticleLeft: Int,
            reticleTop: Int,
            reticleRight: Int,
            reticleBottom: Int
        ): Boolean {
            if (reticleRight <= reticleLeft || reticleBottom <= reticleTop) {
                return true
            }
            return centerX in reticleLeft..reticleRight && centerY in reticleTop..reticleBottom
        }

        /**
         * Sélectionne le meilleur code-barres valide parmi ceux détectés dans une même frame.
         * Privilégie les formats longs (EAN-13 / GTIN-14 / UPC-A) face aux lectures partielles EAN-8,
         * et conserve le candidat en cours en cas d'égalité de longueur pour la stabilité.
         */
        fun selectBestCandidate(validCandidates: List<String>, currentCandidate: String?): String? {
            if (validCandidates.isEmpty()) return null
            var maxLength = 0
            for (candidate in validCandidates) {
                if (candidate.length > maxLength) {
                    maxLength = candidate.length
                }
            }
            val longest = validCandidates.filter { it.length == maxLength }
            if (currentCandidate != null && currentCandidate in longest) {
                return currentCandidate
            }
            return longest.first()
        }

        /**
         * Valide la clé de contrôle GS1 (Mod-10) pour les codes EAN-13, EAN-8, UPC-A (12),
         * GTIN-14 et UPC-E (8 chiffres commençant par 0 ou 1).
         */
        fun isValidGs1Checksum(rawBarcode: String): Boolean {
            val digits = extractDigits(rawBarcode)
            return when (digits.length) {
                12, 13, 14 -> isValidStandardMod10(digits)
                8 -> isValidStandardMod10(digits) || isValidUpcE(digits)
                else -> false
            }
        }

        internal fun isValidStandardMod10(digits: String): Boolean {
            if (digits.length < 2) return false
            var sum = 0
            var step = 0
            for (i in digits.length - 2 downTo 0) {
                val digit = digits[i] - '0'
                val weight = if (step % 2 == 0) 3 else 1
                sum += digit * weight
                step++
            }
            val expectedCheck = (10 - (sum % 10)) % 10
            val actualCheck = digits.last() - '0'
            return expectedCheck == actualCheck
        }

        internal fun expandUpcEToUpcA(upce: String): String? {
            if (upce.length != 8) return null
            val numberSystem = upce[0]
            if (numberSystem != '0' && numberSystem != '1') return null
            val d1 = upce[1]
            val d2 = upce[2]
            val d3 = upce[3]
            val d4 = upce[4]
            val d5 = upce[5]
            val d6 = upce[6]
            val check = upce[7]

            return when (d6) {
                '0', '1', '2' -> "$numberSystem$d1$d2${d6}0000$d3$d4$d5$check"
                '3' -> "$numberSystem$d1$d2${d3}00000$d4$d5$check"
                '4' -> "$numberSystem$d1$d2$d3${d4}00000$d5$check"
                in '5'..'9' -> "$numberSystem$d1$d2$d3$d4${d5}0000$d6$check"
                else -> null
            }
        }

        internal fun isValidUpcE(digits: String): Boolean {
            val expanded = expandUpcEToUpcA(digits) ?: return false
            return isValidStandardMod10(expanded)
        }
    }
}
