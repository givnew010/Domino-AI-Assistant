package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.PlaySide

object StrategyExplanationFormatter {

    fun formatReasons(reasons: List<StrategyReason>, language: AppLanguage): String {
        if (reasons.isEmpty()) return ""
        val sep = if (language == AppLanguage.AR) " • " else " • "
        return reasons.joinToString(sep) { formatReason(it, language) }
    }

    fun formatReason(reason: StrategyReason, language: AppLanguage): String {
        val ar = language == AppLanguage.AR
        return when (reason) {
            is StrategyReason.HighWinRate -> if (ar) {
                "احتمال فوز ${reason.winPct}%"
            } else {
                "${reason.winPct}% win rate"
            }

            is StrategyReason.ForcesOpponentBlock -> if (ar) {
                "احتمال إجبار الخصم على السحب/التمرير ${reason.blockPct}%"
            } else {
                "${reason.blockPct}% chance opponent lacks end"
            }

            is StrategyReason.ShedsHeavyPoints -> if (ar) {
                "التخلص من نقاط عالية (${reason.points})"
            } else {
                "Sheds heavy tile (${reason.points} pts)"
            }

            is StrategyReason.PreservesHandDiversity -> if (ar) {
                "يحافظ على تنوع اليد (${reason.coveredPips} أرقام)"
            } else {
                "Keeps hand flexible (${reason.coveredPips} pips)"
            }

            is StrategyReason.ClearsDangerousDouble -> if (ar) {
                "تصريف الدبل (${reason.pip}|${reason.pip}) قبل احتباسه"
            } else {
                "Clears double ${reason.pip}|${reason.pip} early"
            }

            is StrategyReason.ExploitsWeakOpponentPip -> if (ar) {
                "يستهدف الرقم ${reason.pip} المفقود لدى الخصم"
            } else {
                "Targets weak opponent pip ${reason.pip}"
            }

            StrategyReason.OnlyLegalMove -> if (ar) {
                "الحركة القانونية الوحيدة المتاحة"
            } else {
                "Only legal move available"
            }

            StrategyReason.MustDrawFromMarket -> if (ar) {
                "لا توجد قطعة مطابقة — اسحب من السوق"
            } else {
                "No match — draw from market"
            }

            StrategyReason.MustPassTurn -> if (ar) {
                "لا توجد قطعة مطابقة — مرّر الدور"
            } else {
                "No match — pass turn"
            }

            StrategyReason.ExactEndgameSolved -> if (ar) {
                "حل نهاية الجولة الدقيق (Minimax)"
            } else {
                "Exact endgame solved (Minimax)"
            }
        }
    }

    fun formatSideShort(side: PlaySide, language: AppLanguage): String {
        val ar = language == AppLanguage.AR
        return when (side) {
            PlaySide.LEFT -> if (ar) "اليسار" else "Left"
            PlaySide.RIGHT -> if (ar) "اليمين" else "Right"
            PlaySide.CENTER -> if (ar) "الوسط" else "Center"
            PlaySide.DRAW -> if (ar) "سحب" else "Draw"
            PlaySide.PASS -> if (ar) "تمرير" else "Pass"
        }
    }

    fun formatModeLabel(mode: StrategyMode, language: AppLanguage): String {
        val ar = language == AppLanguage.AR
        return when (mode) {
            StrategyMode.EXACT_MINIMAX -> if (ar) "Minimax الدقيق" else "Exact Minimax"
            StrategyMode.MONTE_CARLO -> "Monte Carlo"
            StrategyMode.FORCED_MOVE -> if (ar) "حركة إجبارية" else "Forced Move"
        }
    }
}
