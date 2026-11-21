package com.opeshealth.workforce.application.achievements;

import java.util.List;
import java.util.Locale;

/**
 * Templated thank-you and congratulation messages from Medicabria, in English and French. Warm, about the staff member's own recorded work only: no
 * clinical claims, no outcomes, no comparison with colleagues. The thresholds are product choices (configurable in code review, not clinical values).
 */
public final class AchievementMessages {
    private AchievementMessages() {}

    public record Text(String en, String fr) {}

    public static final List<Long> PATIENT_THRESHOLDS = List.of(10L, 50L, 100L, 250L, 500L, 1000L, 2500L, 5000L, 10000L);
    public static final List<Long> TASK_THRESHOLDS = List.of(100L, 500L, 1000L, 2500L, 5000L, 10000L, 25000L, 50000L);
    public static final List<Long> STREAK_THRESHOLDS = List.of(5L, 10L, 30L, 60L, 100L);

    static String n(long v, Locale l) { return String.format(l, "%,d", v).replace(' ', ' ').replace(' ', ' '); }

    public static Text thankYou(String name) {
        String who = name == null || name.isBlank() ? "" : ", " + name.strip();
        return new Text("Thank you" + who + ". Your care and dedication make a real difference to the people who count on you. With gratitude, Medicabria.",
                "Merci" + who + ". Votre engagement et votre dévouement font une vraie différence pour celles et ceux qui comptent sur vous. Avec gratitude, Medicabria.");
    }

    public static Text milestone(String kind, long threshold) {
        String en = n(threshold, Locale.ENGLISH), fr = n(threshold, Locale.FRENCH);
        return switch (kind) {
            case "patients" -> new Text("Congratulations on reaching " + en + " patients attended! Thank you for every one of them. With gratitude, Medicabria.",
                    "Félicitations : vous avez atteint " + fr + " patients accompagnés ! Merci pour chacun d'entre eux. Avec gratitude, Medicabria.");
            case "tasks" -> new Text("Congratulations on " + en + " tasks recorded: a remarkable contribution to your team. Thank you! With gratitude, Medicabria.",
                    "Félicitations pour vos " + fr + " tâches enregistrées : une contribution remarquable à votre équipe. Merci ! Avec gratitude, Medicabria.");
            case "streak" -> new Text(en + " days in a row of recorded work. Thank you for your steady commitment! With gratitude, Medicabria.",
                    fr + " jours d'affilée de travail enregistré. Merci pour votre engagement constant ! Avec gratitude, Medicabria.");
            default -> throw new IllegalArgumentException(kind);
        };
    }
}
