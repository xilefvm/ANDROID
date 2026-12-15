package app.kylqex

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun Profile.displayName() = ui(if (id == "work") R.string.profile_work else R.string.profile_personal)

@Composable
fun PhoneAction.localizedTitle() = when (kind) {
    "call" -> ui(R.string.call_person, who)
    "whatsapp" -> ui(R.string.whatsapp_person, who)
    "event" -> text
    "alarm" -> ui(R.string.alarm_time, hour, minute)
    else -> ui(R.string.timer_time, duration)
}

@Composable
fun PhoneAction.localizedDetail(): String = when (kind) {
    "whatsapp" -> "«$text»"
    "event" -> DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(AppLanguage.current(LocalContext.current).locale)
        .format(Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())) + " · $minutes min"
    "alarm", "timer" -> text
    else -> ""
}

@Composable
fun PhoneAction.localizedButton() = ui(when (kind) {
    "call" -> R.string.call
    "whatsapp" -> R.string.open_whatsapp
    "event" -> R.string.add_calendar
    "alarm" -> R.string.set_alarm
    else -> R.string.start
})

@Composable
fun Assistant.displayName(): String {
    if (custom) return name
    if (id.startsWith("skill-")) {
        return SKILLS.find { "skill-" + it.id == id }?.localized()?.name ?: name
    }
    return when (id) {
        "writer" -> ui(R.string.assistant_writer)
        "translator" -> ui(R.string.assistant_translator)
        "coder" -> ui(R.string.assistant_coder)
        "tutor" -> ui(R.string.assistant_tutor)
        "summary" -> ui(R.string.assistant_summary)
        "ideas" -> ui(R.string.assistant_ideas)
        "prompter" -> ui(R.string.assistant_prompter)
        "coach" -> ui(R.string.assistant_coach)
        else -> name
    }
}

private data class SkillStrings(val name: Int, val description: Int, val starter: Int = 0)

private val skillStrings = mapOf(
    "reply" to SkillStrings(R.string.skill_reply_name, R.string.skill_reply_desc, R.string.skill_reply_starter),
    "fix" to SkillStrings(R.string.skill_fix_name, R.string.skill_fix_desc, R.string.skill_fix_starter),
    "tone" to SkillStrings(R.string.skill_tone_name, R.string.skill_tone_desc, R.string.skill_tone_starter),
    "summary" to SkillStrings(R.string.skill_summary_name, R.string.skill_summary_desc, R.string.skill_summary_starter),
    "eli5" to SkillStrings(R.string.skill_eli5_name, R.string.skill_eli5_desc, R.string.skill_eli5_starter),
    "cards" to SkillStrings(R.string.skill_cards_name, R.string.skill_cards_desc, R.string.skill_cards_starter),
    "doc" to SkillStrings(R.string.skill_doc_name, R.string.skill_doc_desc, R.string.skill_doc_starter),
    "translate" to SkillStrings(R.string.skill_translate_name, R.string.skill_translate_desc, R.string.skill_translate_starter),
    "plan" to SkillStrings(R.string.skill_plan_name, R.string.skill_plan_desc, R.string.skill_plan_starter),
    "math" to SkillStrings(R.string.skill_math_name, R.string.skill_math_desc, R.string.skill_math_starter),
    "recipe" to SkillStrings(R.string.skill_recipe_name, R.string.skill_recipe_desc, R.string.skill_recipe_starter),
    "receipt" to SkillStrings(R.string.skill_receipt_name, R.string.skill_receipt_desc, R.string.skill_receipt_starter),
    "read" to SkillStrings(R.string.skill_read_name, R.string.skill_read_desc, R.string.skill_read_starter),
    "describe" to SkillStrings(R.string.skill_describe_name, R.string.skill_describe_desc, R.string.skill_describe_starter),
    "ideas" to SkillStrings(R.string.skill_ideas_name, R.string.skill_ideas_desc, R.string.skill_ideas_starter),
    "art" to SkillStrings(R.string.skill_art_name, R.string.skill_art_desc),
    "email" to SkillStrings(R.string.skill_email_name, R.string.skill_email_desc, R.string.skill_email_starter),
    "minutes" to SkillStrings(R.string.skill_minutes_name, R.string.skill_minutes_desc, R.string.skill_minutes_starter),
    "report" to SkillStrings(R.string.skill_report_name, R.string.skill_report_desc, R.string.skill_report_starter),
    "slides" to SkillStrings(R.string.skill_slides_name, R.string.skill_slides_desc, R.string.skill_slides_starter),
    "excel" to SkillStrings(R.string.skill_excel_name, R.string.skill_excel_desc, R.string.skill_excel_starter),
    "customer" to SkillStrings(R.string.skill_customer_name, R.string.skill_customer_desc, R.string.skill_customer_starter),
    "negotiate" to SkillStrings(R.string.skill_negotiate_name, R.string.skill_negotiate_desc, R.string.skill_negotiate_starter),
    "swot" to SkillStrings(R.string.skill_swot_name, R.string.skill_swot_desc, R.string.skill_swot_starter),
    "decide" to SkillStrings(R.string.skill_decide_name, R.string.skill_decide_desc, R.string.skill_decide_starter),
    "priorities" to SkillStrings(R.string.skill_priorities_name, R.string.skill_priorities_desc, R.string.skill_priorities_starter),
    "cv" to SkillStrings(R.string.skill_cv_name, R.string.skill_cv_desc, R.string.skill_cv_starter),
    "interview" to SkillStrings(R.string.skill_interview_name, R.string.skill_interview_desc, R.string.skill_interview_starter),
    "linkedin" to SkillStrings(R.string.skill_linkedin_name, R.string.skill_linkedin_desc, R.string.skill_linkedin_starter),
    "procedure" to SkillStrings(R.string.skill_procedure_name, R.string.skill_procedure_desc, R.string.skill_procedure_starter),
    "feedback" to SkillStrings(R.string.skill_feedback_name, R.string.skill_feedback_desc, R.string.skill_feedback_starter),
    "complaint" to SkillStrings(R.string.skill_complaint_name, R.string.skill_complaint_desc, R.string.skill_complaint_starter),
    "call" to SkillStrings(R.string.skill_call_name, R.string.skill_call_desc, R.string.skill_call_starter),
    "whatsapp" to SkillStrings(R.string.skill_whatsapp_name, R.string.skill_whatsapp_desc, R.string.skill_whatsapp_starter),
    "remind" to SkillStrings(R.string.skill_remind_name, R.string.skill_remind_desc, R.string.skill_remind_starter),
    "quiz" to SkillStrings(R.string.skill_quiz_name, R.string.skill_quiz_desc, R.string.skill_quiz_starter),
    "code" to SkillStrings(R.string.skill_code_name, R.string.skill_code_desc, R.string.skill_code_starter),
    "shopping" to SkillStrings(R.string.skill_shopping_name, R.string.skill_shopping_desc, R.string.skill_shopping_starter),
    "trip" to SkillStrings(R.string.skill_trip_name, R.string.skill_trip_desc, R.string.skill_trip_starter),
    "translatephoto" to SkillStrings(R.string.skill_translatephoto_name, R.string.skill_translatephoto_desc, R.string.skill_translatephoto_starter),
    "homework" to SkillStrings(R.string.skill_homework_name, R.string.skill_homework_desc, R.string.skill_homework_starter),
    "transcribe" to SkillStrings(R.string.skill_transcribe_name, R.string.skill_transcribe_desc, R.string.skill_transcribe_starter),
    "voicenote" to SkillStrings(R.string.skill_voicenote_name, R.string.skill_voicenote_desc, R.string.skill_voicenote_starter),
    "story" to SkillStrings(R.string.skill_story_name, R.string.skill_story_desc, R.string.skill_story_starter),
    "gift" to SkillStrings(R.string.skill_gift_name, R.string.skill_gift_desc, R.string.skill_gift_starter),
)

@Composable
fun Skill.localized(): Skill {
    val labels = skillStrings[id] ?: return this
    return copy(name = ui(labels.name), desc = ui(labels.description),
        starter = if (labels.starter == 0) "" else ui(labels.starter))
}

@Composable
fun categoryLabel(category: String) = when (category) {
    CUSTOM_SKILLS -> ui(R.string.workshop_custom_skills)
    "Escribir" -> ui(R.string.category_write)
    "Aprender" -> ui(R.string.category_learn)
    "Móvil" -> ui(R.string.category_phone)
    "Día a día" -> ui(R.string.category_everyday)
    "Fotos" -> ui(R.string.category_photos)
    "Creatividad" -> ui(R.string.category_creative)
    "Audio" -> ui(R.string.category_audio)
    else -> category
}

private data class PromptStrings(val title: Int, val question: Int, val why: Int, val example: Int, val suggestions: Int = 0)

private val promptStrings = mapOf(
    "role" to PromptStrings(R.string.part_role_title, R.string.part_role_question,
        R.string.part_role_why, R.string.part_role_example, R.string.part_role_suggestions),
    "task" to PromptStrings(R.string.part_task_title, R.string.part_task_question,
        R.string.part_task_why, R.string.part_task_example),
    "context" to PromptStrings(R.string.part_context_title, R.string.part_context_question,
        R.string.part_context_why, R.string.part_context_example),
    "format" to PromptStrings(R.string.part_format_title, R.string.part_format_question,
        R.string.part_format_why, R.string.part_format_example, R.string.part_format_suggestions),
    "tone" to PromptStrings(R.string.part_tone_title, R.string.part_tone_question,
        R.string.part_tone_why, R.string.part_tone_example, R.string.part_tone_suggestions),
    "example" to PromptStrings(R.string.part_example_title, R.string.part_example_question,
        R.string.part_example_why, R.string.part_example_example),
    "limits" to PromptStrings(R.string.part_limits_title, R.string.part_limits_question,
        R.string.part_limits_why, R.string.part_limits_example, R.string.part_limits_suggestions),
)

@Composable
fun PromptPart.localized(): PromptPart {
    val labels = promptStrings.getValue(key)
    return copy(title = ui(labels.title), question = ui(labels.question), why = ui(labels.why), example = ui(labels.example),
        suggestions = if (labels.suggestions == 0) emptyList() else ui(labels.suggestions).split(';'))
}

fun localizedPromptLine(context: Context, field: String, value: String): String = context.getString(when (field) {
    "role" -> R.string.line_role
    "task" -> R.string.line_task
    "context" -> R.string.line_context
    "format" -> R.string.line_format
    "tone" -> R.string.line_tone
    "example" -> R.string.line_example
    "limits" -> R.string.line_limits
    else -> error("Unknown prompt field: $field")
}, value)

@Composable
fun localizedTemplates(): Map<String, Map<String, String>> {
    val context = LocalContext.current
    if (AppLanguage.current(context) == AppLanguage.SPANISH) return PROMPT_TEMPLATES
    return mapOf(
        ui(R.string.template_email) to mapOf("task" to ui(R.string.template_email_task), "format" to ui(R.string.template_email_format)),
        ui(R.string.template_study) to mapOf("task" to ui(R.string.template_study_task), "format" to ui(R.string.template_study_format)),
        ui(R.string.template_travel) to mapOf("task" to ui(R.string.template_travel_task), "format" to ui(R.string.template_travel_format)),
        ui(R.string.template_code) to mapOf("task" to ui(R.string.template_code_task), "format" to ui(R.string.template_code_format)),
    )
}

@Composable
fun localizedScoreLabel(score: Int) = ui(when {
    score < 40 -> R.string.score_missing
    score < 60 -> R.string.score_basic
    score < 80 -> R.string.score_good
    score < 100 -> R.string.score_very_good
    else -> R.string.score_perfect
})
