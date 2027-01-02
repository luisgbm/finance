package com.luisgbm.finance.data.local

import androidx.room.TypeConverter
import com.luisgbm.finance.domain.model.CategoryType
import com.luisgbm.finance.domain.model.EntryType
import com.luisgbm.finance.domain.model.RepeatFrequency
import com.luisgbm.finance.domain.model.MovementKind
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Stores dates as `yyyy-MM-dd HH:mm:ss` text, which also sorts chronologically, and enums as lower
 * snake_case names. The desktop predecessor did the same, and its files can be imported.
 */
class Converters {
    @TypeConverter
    fun dateToText(date: LocalDateTime?): String? = date?.truncatedTo(ChronoUnit.SECONDS)?.format(DATE_FORMAT)

    @TypeConverter
    fun textToDate(text: String?): LocalDateTime? = text?.let { LocalDateTime.parse(it, DATE_FORMAT) }

    @TypeConverter
    fun categoryTypeToText(value: CategoryType?): String? = value?.toText()

    @TypeConverter
    fun textToCategoryType(text: String?): CategoryType? = text?.toEnum<CategoryType>()

    @TypeConverter
    fun textToEntryType(text: String?): EntryType? = text?.toEnum<EntryType>()

    @TypeConverter
    fun kindToText(value: MovementKind?): String? = value?.toText()

    @TypeConverter
    fun textToKind(text: String?): MovementKind? = text?.toEnum<MovementKind>()

    @TypeConverter
    fun frequencyToText(value: RepeatFrequency?): String? = value?.toText()

    @TypeConverter
    fun textToFrequency(text: String?): RepeatFrequency? = text?.toEnum<RepeatFrequency>()

    private fun Enum<*>.toText() = name.lowercase(Locale.ROOT)
    private inline fun <reified T : Enum<T>> String.toEnum() = enumValueOf<T>(uppercase(Locale.ROOT))

    private companion object {
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
    }
}
