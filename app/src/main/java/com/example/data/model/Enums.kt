package com.example.data.model

enum class StudyStatus(val label: String, val sortRank: Int) {
    NOT_STUDIED("Not studied", 0),
    STUDIED("Studied", 1),
    REVISED("Revised", 2);

    companion object {
        fun fromString(value: String): StudyStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NOT_STUDIED
    }
}

enum class SessionType(val label: String) {
    LECTURE("Lecture"),
    LAB("Lab");

    companion object {
        fun fromRaw(raw: String): SessionType {
            val cleaned = raw.trim().lowercase()
            return if (cleaned.contains("lab") || cleaned.contains("practical") || cleaned.contains("dissect")) {
                LAB
            } else {
                LECTURE
            }
        }
    }
}

enum class MaterialType(val label: String) {
    PDF("PDF"),
    IMAGE("Image"),
    LINK("Link"),
    TEXT("Text");

    companion object {
        fun fromString(value: String): MaterialType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TEXT
    }
}

enum class LectureSortOption(val label: String) {
    SUBJECT("Subject"),
    WEEK("Week"),
    NAME("Name"),
    LEAST_DONE("Least done");

    companion object {
        fun fromString(value: String?): LectureSortOption =
            entries.firstOrNull { it.name == value } ?: WEEK
    }
}

enum class SubjectSortOption(val label: String) {
    CUSTOM("Custom order"),
    NAME("Name (A–Z)"),
    LEAST_DONE("Least done"),
    MOST_DONE("Most done");

    companion object {
        fun fromString(value: String?): SubjectSortOption =
            entries.firstOrNull { it.name == value } ?: CUSTOM
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    fun next(): ThemeMode = when (this) {
        SYSTEM -> LIGHT
        LIGHT -> DARK
        DARK -> SYSTEM
    }

    companion object {
        fun fromString(value: String?): ThemeMode =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

enum class MainTab(val label: String) {
    HOME("Home"),
    SUBJECTS("Subjects"),
    PROGRESS("Progress"),
    MATERIAL("Material")
}

enum class AppLanguage(val code: String, val toggleLabel: String) {
    ENGLISH("en", "AR"),
    ARABIC("ar", "EN");

    fun toggle(): AppLanguage = if (this == ENGLISH) ARABIC else ENGLISH

    companion object {
        fun fromString(value: String?): AppLanguage =
            entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) || it.code.equals(value, ignoreCase = true)
            } ?: ENGLISH
    }
}
