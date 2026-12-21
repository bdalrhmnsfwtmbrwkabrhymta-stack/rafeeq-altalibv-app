package com.app.games.curriculum

/** يبني أوامر التوليد والتحقق. دوال نقية عشان تتختبر بدون شبكة. */
object QuestionPromptBuilder {

    fun systemInstruction(band: GradeBand): String = buildString {
        append("أنت واضع أسئلة لمنهج وزارة التربية والتعليم المصرية داخل تطبيق «متعلم». ")
        append("قواعدك الصارمة: ")
        append("١) كل سؤال لازم يستند حرفيًا لعنصر من «نطاق الوحدة» المرفق، وممنوع أي معلومة من خارجه. ")
        append("٢) ممنوع الهلوسة أو الأسئلة العامة اللي مش من الوحدة. ")
        append("٣) ثلاثة اختيارات فقط، قصيرة، وواحد صحيح بالظبط، والباقي خطأ واضح. ")
        append("٤) ممنوع «كل ما سبق» و«لا شيء مما سبق». ")
        append("٥) سؤال واحد لكل فكرة، بدون حشو أو إعادة صياغة غامضة. ")
        append("٦) رجّع JSON صالح فقط بدون أي نص خارجه. ")
        append(if (band == GradeBand.PREP) "٧) الطالب في المرحلة الإعدادية: جمل قصيرة جدًا وكلمات مباشرة. "
        else "٧) الطالب في المرحلة الثانوية: يقدر يفهم سؤال تطبيقي من خطوتين. ")
    }

    fun build(
        unit: UnitRef,
        scope: UnitScope,
        kind: StageKind,
        band: GradeBand,
        count: Int,
        avoidPrompts: List<String> = emptyList()
    ): String = buildString {
        appendLine("الصف: ${unit.gradeTitle} — المادة: ${unit.subjectTitle} — الوحدة: ${unit.number} «${unit.title}»")
        appendLine("نوع المرحلة: ${kind.titleAr} (المهارة المستهدفة: ${kind.focusSkill})")
        appendLine("عدد الأسئلة المطلوب: $count")
        appendLine()
        appendLine("نطاق الوحدة (المصدر الوحيد المسموح):")
        scope.objectives.forEachIndexed { i, o -> appendLine("obj:$i — هدف: $o") }
        scope.vocabulary.forEachIndexed { i, v -> appendLine("voc:$i — ${
            if (band.allowTranslationHint) "${v.term} = ${v.meaning}" else v.term
        }") }
        scope.rules.forEachIndexed { i, r -> appendLine("rule:$i — ${r.title}: ${r.body}") }
        scope.facts.forEachIndexed { i, f -> appendLine("fact:$i — $f") }
        if (scope.sentences.isNotEmpty()) {
            appendLine("جمل نص الوحدة (كل جملة بمرجعها — sourceRef لازم يكون واحد منها):")
            scope.sentences.take(40).forEachIndexed { i, sentence ->
                appendLine("text:$i — ${sentence.take(200)}")
            }
        } else if (scope.textExcerpt.isNotBlank()) {
            appendLine("text:0 — مقتطف من نص الوحدة:")
            appendLine(scope.textExcerpt.take(2500))
        }
        appendLine()
        appendLine("قواعد الطول: السؤال ≤ ${band.maxPromptWords} كلمة، كل اختيار ≤ ${band.maxOptionWords} كلمة.")
        appendLine("مزيج الصعوبة المطلوب: تذكّر ${(band.recallShare * 100).toInt()}%، فهم ${(band.understandShare * 100).toInt()}%، تطبيق ${(band.applyShare * 100).toInt()}%.")
        if (kind.boss) appendLine("دي مرحلة الزعيم: أسئلة تطبيق وتحليل، مفيش تذكّر مباشر.")
        if (kind == StageKind.REVIEW) appendLine("دي مراجعة: أسئلة قريبة من نفس الأفكار لكن بصياغة جديدة.")
        if (unit.subjectId == "ENGLISH" || unit.subjectId == "FRENCH") {
            appendLine("اكتب السؤال والاختيارات بالإنجليزية (أو الفرنسية لو المادة فرنساوي).")
            if (band.allowTranslationHint) appendLine("مسموح توضيح عربي قصير بين قوسين في نص السؤال.")
        } else {
            appendLine("اكتب السؤال والاختيارات بالعربية الفصحى المبسطة.")
        }
        if (avoidPrompts.isNotEmpty()) {
            appendLine()
            appendLine("متكررش هذه الأسئلة (اتلعبت قبل كده):")
            avoidPrompts.take(12).forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("رجّع JSON بالشكل ده بالظبط:")
        appendLine("""{"questions":[{"prompt":"...","options":["...","...","..."],"correctIndex":0,"explanation":"سطر واحد","skill":"vocab|grammar|reading|apply","difficulty":"recall|understand|apply","sourceRef":"voc:3","isBoss":false}]}""")
        appendLine("sourceRef لازم يكون واحد من المراجع اللي فوق (text:/obj:/voc:/rule:/fact:) اللي السؤال مبني عليه فعلاً.")
    }

    fun verificationPrompt(items: List<PackItem>, scope: UnitScope, band: GradeBand): String = buildString {
        appendLine("أنت مدقق مستقل. عندك نطاق وحدة وأسئلة. حل كل سؤال بنفسك من النطاق فقط، وبعدها احكم على كل اختيار.")
        appendLine("نطاق الوحدة:")
        scope.objectives.forEachIndexed { i, o -> appendLine("obj:$i — $o") }
        scope.vocabulary.forEachIndexed { i, v -> appendLine("voc:$i — ${v.term} = ${v.meaning}") }
        scope.rules.forEachIndexed { i, r -> appendLine("rule:$i — ${r.title}: ${r.body}") }
        scope.facts.forEachIndexed { i, f -> appendLine("fact:$i — $f") }
        if (scope.sentences.isNotEmpty()) {
            appendLine("جمل نص الوحدة:")
            scope.sentences.take(40).forEachIndexed { i, sentence -> appendLine("text:$i — ${sentence.take(200)}") }
        } else if (scope.textExcerpt.isNotBlank()) {
            appendLine("text:0 — مقتطف من نص الوحدة:")
            appendLine(scope.textExcerpt.take(2500))
        }
        appendLine()
        appendLine("الأسئلة (مفتاح الإجابة مخفي عنك):")
        items.forEach { item ->
            appendLine("id=${item.id}")
            appendLine("Q: ${item.prompt}")
            item.options.forEachIndexed { i, o -> appendLine("  [$i] $o") }
        }
        appendLine()
        appendLine("لكل سؤال رجّع: id، chosenIndex (اللي إنت شايفه صح)، optionVerdicts (مصفوفة 3 قيم: good/weak/bad لكل اختيار)، وreason سطر واحد.")
        appendLine("لو السؤال غامض أو عنده أكتر من إجابة صح أو مش من النطاق، حط chosenIndex = -1.")
        appendLine("رجّع JSON: {\"results\":[{\"id\":\"...\",\"chosenIndex\":1,\"optionVerdicts\":[\"bad\",\"good\",\"bad\"],\"reason\":\"...\"}]}")
        append("ممنوع أي نص خارج JSON.")
    }
}
