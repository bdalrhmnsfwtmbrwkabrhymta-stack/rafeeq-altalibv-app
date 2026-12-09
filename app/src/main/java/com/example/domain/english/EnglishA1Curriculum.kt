package com.example.domain.english

/**
 * Level A1 curriculum: units -> lessons -> slides.
 *
 * Every lesson here is authored content, not a placeholder: each one has an objective,
 * a rule explained in Egyptian Arabic, an exercise with a real expected answer, and an
 * explanation for the wrong answer. Ids are stable because progress is stored against them.
 */
data class A1Lesson(
    val id: String,
    val title: String,
    val goalArabic: String,
    val minutes: Int,
    val slides: List<A1Slide>
)

data class A1Unit(
    val id: String,
    val order: Int,
    val title: String,
    val summaryArabic: String,
    val lessons: List<A1Lesson>
)

data class A1Slide(
    val kind: A1SlideKind,
    val title: String,
    val bullets: List<String>,
    val exampleEnglish: String = "",
    val exampleArabic: String = "",
    val exercisePrompt: String = "",
    val exerciseHint: String = "",
    val expectedAnswer: String = "",
    val explanationOnWrong: String = ""
)

enum class A1SlideKind { RULE, EXAMPLE, EXERCISE, SPEAK }

object EnglishA1Curriculum {

    val UNITS: List<A1Unit> = listOf(
        A1Unit(
            id = "a1-u1",
            order = 1,
            title = "الوحدة ١: أعرف نفسي",
            summaryArabic = "تقول اسمك، منين، وبتعمل إيه، وتسأل غيرك نفس الأسئلة.",
            lessons = listOf(
                A1Lesson(
                    id = "a1-u1-l1",
                    title = "فعل be: am / is / are",
                    goalArabic = "تكوّن جملة تعريف بنفسك صح باستخدام am / is / are.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة في سطرين",
                            bullets = listOf(
                                "I بتروح معاها am: I am a student.",
                                "He / She / It بتروح معاها is: He is a teacher.",
                                "You / We / They بتروح معاها are: They are friends."
                            ),
                            exampleEnglish = "I am from Egypt.",
                            exampleArabic = "أنا من مصر."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "خد بالك من الاختصار",
                            bullets = listOf(
                                "I am = I'm",
                                "He is = He's",
                                "They are = They're",
                                "في الكلام العادي بنختصر، وفي الكتابة الرسمية بنكتب كامل."
                            ),
                            exampleEnglish = "She's a doctor. They're at home.",
                            exampleArabic = "هي دكتورة. هم في البيت."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "جرّب بنفسك",
                            bullets = listOf("اختار الفعل الصح للجملة اللي تحت."),
                            exercisePrompt = "My brother ___ a dentist.",
                            exerciseHint = "brother = he",
                            expectedAnswer = "is",
                            explanationOnWrong = "brother مفرد غايب، يعني he، وعشان كده بنستخدم is مش are ولا am."
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "اتكلم",
                            bullets = listOf("قول جملتين عن نفسك: اسمك ومكانك."),
                            exercisePrompt = "I ___ from Egypt. I ___ a student.",
                            exerciseHint = "الاتنين مع I",
                            expectedAnswer = "am am",
                            explanationOnWrong = "مع I بنستخدم am دايماً، مفيش استثناء."
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u1-l2",
                    title = "أسئلة التعريف: What's your name?",
                    goalArabic = "تسأل وتجاوب على أسئلة التعريف الأساسية.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "السؤال بيقلب الجملة",
                            bullets = listOf(
                                "الجملة: You are a student.",
                                "السؤال: Are you a student?",
                                "بفعل be بنقدّم الفعل قبل الفاعل، مش بنستخدم do."
                            ),
                            exampleEnglish = "What's your name? — My name is Omar.",
                            exampleArabic = "اسمك إيه؟ — اسمي عمر."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "أربع أسئلة بتتكرر كل يوم",
                            bullets = listOf(
                                "What's your name?",
                                "Where are you from?",
                                "How old are you?",
                                "What do you do?"
                            ),
                            exampleEnglish = "Where are you from? — I'm from Tanta.",
                            exampleArabic = "إنت منين؟ — أنا من طنطا."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "اكتب السؤال",
                            bullets = listOf("رتّب الكلمات وعمل سؤال صح."),
                            exercisePrompt = "from / you / are / where / ?",
                            exerciseHint = "السؤال يبدأ بأداة الاستفهام",
                            expectedAnswer = "where are you from?",
                            explanationOnWrong = "الترتيب الصح: أداة الاستفهام، ثم الفعل are، ثم الفاعل you: Where are you from?"
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u1-l3",
                    title = "الضمائر والملكية: my / your / his / her",
                    goalArabic = "تستخدم ضمائر الملكية مع أفراد أسرتك وأصحابك.",
                    minutes = 5,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "مين بيملك إيه",
                            bullets = listOf(
                                "I → my",
                                "you → your",
                                "he → his",
                                "she → her",
                                "we → our",
                                "they → their"
                            ),
                            exampleEnglish = "Her name is Salma. His father is a farmer.",
                            exampleArabic = "اسمها سلمى. أبوه فلاح."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "املأ الفراغ",
                            bullets = listOf("اختار ضمير الملكية المناسب."),
                            exercisePrompt = "This is my sister. ___ name is Nour.",
                            exerciseHint = "sister = she",
                            expectedAnswer = "her",
                            explanationOnWrong = "sister مؤنث، فبنستخدم her مش his."
                        )
                    )
                )
            )
        ),
        A1Unit(
            id = "a1-u2",
            order = 2,
            title = "الوحدة ٢: يومي",
            summaryArabic = "تتكلم عن روتينك اليومي والوقت، وتستخدم المضارع البسيط صح.",
            lessons = listOf(
                A1Lesson(
                    id = "a1-u2-l1",
                    title = "المضارع البسيط مع I / you / we / they",
                    goalArabic = "تحكي عن habits يومية من غير إضافة s.",
                    minutes = 7,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "الفعل بيفضل زي ما هو",
                            bullets = listOf(
                                "مع I / you / we / they الفعل مبياخدش s.",
                                "I study every day.",
                                "They play football on Friday.",
                                "النفي: don't + الفعل."
                            ),
                            exampleEnglish = "I don't drink coffee at night.",
                            exampleArabic = "أنا مش بشرب قهوة بالليل."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "صحّح الجملة",
                            bullets = listOf("الجملة فيها غلطة واحدة، اكتبها صح."),
                            exercisePrompt = "They plays tennis every Sunday.",
                            exerciseHint = "They جمع",
                            expectedAnswer = "they play tennis every sunday",
                            explanationOnWrong = "مع they الفعل بيبقى play من غير s؛ الـ s بتيجي مع he / she / it بس."
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u2-l2",
                    title = "المضارع البسيط مع he / she / it",
                    goalArabic = "تضيف s في المكان الصح وتفرّق بين الحالات.",
                    minutes = 7,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "قاعدة الـ s",
                            bullets = listOf(
                                "he / she / it → الفعل + s: He works.",
                                "الأفعال اللي بتخلص بـ o, sh, ch, ss → + es: She goes, He watches.",
                                "الفعل اللي آخره y بعد حرف ساكن → y بتتحول ies: study → studies."
                            ),
                            exampleEnglish = "She studies in the morning and works in the evening.",
                            exampleArabic = "هي بتدرس الصبح وبتشتغل بالليل."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "اختار الصح",
                            bullets = listOf("فعل واحد بس هو الصح."),
                            exercisePrompt = "My father ___ at six every morning. (wake / wakes)",
                            exerciseHint = "father = he",
                            expectedAnswer = "wakes",
                            explanationOnWrong = "father مفرد غايب = he، فالفعل بياخد s: wakes."
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u2-l3",
                    title = "الوقت وحروف الجر: at / on / in",
                    goalArabic = "تقول الساعة واليوم والشهر صح.",
                    minutes = 5,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "تلات حروف وتلات استخدامات",
                            bullets = listOf(
                                "at للساعة: at 7 o'clock",
                                "on لليوم: on Monday",
                                "in للشهر والسنة: in July, in 2026"
                            ),
                            exampleEnglish = "I have a lesson at 5 on Tuesday.",
                            exampleArabic = "عندي درس الساعة ٥ يوم الثلاثاء."
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط حرف الجر",
                            bullets = listOf("اختار at / on / in."),
                            exercisePrompt = "We travel ___ August.",
                            exerciseHint = "August شهر",
                            expectedAnswer = "in",
                            explanationOnWrong = "أسماء الشهور بتاخد in: in August."
                        )
                    )
                )
            )
        )
    )

    fun allLessons(): List<A1Lesson> = UNITS.flatMap { it.lessons }

    fun lessonById(id: String): A1Lesson? = allLessons().firstOrNull { it.id == id }

    fun totalLessons(): Int = allLessons().size
}
