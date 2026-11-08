package com.thecorner.presentation.balance

import com.thecorner.domain.balance.FormField
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The two pieces of JavaScript that talk to a merchant's page.
 *
 * Kept to reading the form and writing two values. Nothing here clicks a
 * button, submits anything, or touches a human-verification widget: the page
 * is driven by the person, and this only spares them typing nineteen digits.
 *
 * The decision of which field gets what is deliberately NOT made here. It
 * lives in `AutofillPlanner`, in Kotlin, where it can be tested — putting a
 * card number in the wrong box is the one failure worth guarding against,
 * and untestable JavaScript is a poor place to guard it.
 */
object AutofillBridge {

    /**
     * Reports every visible input the page offers.
     *
     * Invisible fields are skipped — they are usually leftovers or honeypots
     * — but the original index is preserved, so writing back addresses the
     * same element the reading saw.
     */
    val READ_FIELDS_JS: String = """
        (function () {
          var inputs = document.querySelectorAll('input');
          var out = [];
          for (var i = 0; i < inputs.length; i++) {
            var el = inputs[i];
            var box = el.getBoundingClientRect();
            if (box.width === 0 && box.height === 0) continue;
            var label = '';
            if (el.labels && el.labels.length > 0) label = el.labels[0].innerText || '';
            if (!label && el.id) {
              var tag = document.querySelector('label[for="' + el.id + '"]');
              if (tag) label = tag.innerText || '';
            }
            if (!label) label = el.getAttribute('aria-label') || '';
            out.push({
              index: i,
              type: (el.type || 'text'),
              name: (el.name || ''),
              id: (el.id || ''),
              placeholder: (el.placeholder || ''),
              label: label,
              maxLength: (el.maxLength === undefined ? -1 : el.maxLength)
            });
          }
          return JSON.stringify(out);
        })();
    """.trimIndent()

    /**
     * Writes one value into one field.
     *
     * Goes through the native value setter and then fires input and change
     * events. Assigning `el.value` directly is invisible to React and Vue,
     * which keep their own copy of the state: the box would show the number
     * and the site would submit an empty field.
     */
    fun fillJs(index: Int, value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "")
        return """
            (function () {
              var el = document.querySelectorAll('input')[$index];
              if (!el) return 'missing';
              var proto = window.HTMLInputElement.prototype;
              var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
              setter.call(el, '$escaped');
              el.dispatchEvent(new Event('input', { bubbles: true }));
              el.dispatchEvent(new Event('change', { bubbles: true }));
              return 'ok';
            })();
        """.trimIndent()
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Parses what the page reported.
     *
     * Returns an empty list on anything unexpected: a page that answers
     * something we cannot read is a page we fill nothing into.
     */
    fun parseFields(rawEvaluateResult: String?): List<FormField> = runCatching {
        val raw = rawEvaluateResult?.takeIf { it.isNotBlank() && it != "null" } ?: return emptyList()
        // evaluateJavascript hands back a JSON-encoded value, so a returned
        // string arrives quoted and escaped.
        val inner = json.parseToJsonElement(raw).jsonPrimitive.content
        json.parseToJsonElement(inner).jsonArray.map { element ->
            val o = element.jsonObject
            FormField(
                index = o["index"]!!.jsonPrimitive.content.toInt(),
                type = o["type"]?.jsonPrimitive?.content.orEmpty(),
                name = o["name"]?.jsonPrimitive?.content.orEmpty(),
                id = o["id"]?.jsonPrimitive?.content.orEmpty(),
                placeholder = o["placeholder"]?.jsonPrimitive?.content.orEmpty(),
                label = o["label"]?.jsonPrimitive?.content.orEmpty(),
                maxLength = o["maxLength"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1,
            )
        }
    }.getOrDefault(emptyList())
}
