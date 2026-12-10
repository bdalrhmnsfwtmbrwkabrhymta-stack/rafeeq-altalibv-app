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
                            explanationOnWrong = "مع I بنستخدم am دايمًا، مفيش استثناء."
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
        ),
        A1Unit(
            id = "a1-u3",
            order = 3,
            title = "الوحدة ٣: يومي وشغلي",
            summaryArabic = "تحكي عن يومك وشغلك بالمضارع البسيط، وتقول الساعة واليوم صح.",
            lessons = listOf(
                A1Lesson(
                    id = "a1-u3-l1",
                    title = "المضارع البسيط: I work / he works",
                    goalArabic = "تحكي عن حاجة بتعملها كل يوم وتضيف s مع he / she / it.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة في سطرين",
                            bullets = listOf(
                                "مع I / You / We / They الفعل بيفضل زي ما هو: I work in a shop.",
                                "مع He / She / It بنزوّد s على الفعل: He works in a bank.",
                                "لو الفعل خالص بـ o / sh / ch / ss بنزوّد es: He goes, she watches."
                            ),
                            exampleEnglish = "She works in a hospital.",
                            exampleArabic = "هي بتشتغل في مستشفى.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "أمثلة من اليوم",
                            bullets = listOf(
                                "I wake up at seven every day.",
                                "My brother studies English at night.",
                                "They go to work by bus."
                            ),
                            exampleEnglish = "My brother studies English at night.",
                            exampleArabic = "أخويا بيدرس إنجليزي بالليل.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "كمّل الجملة",
                            bullets = listOf(
                                "اختار الشكل الصح للفعل بين القوسين."
                            ),
                            exercisePrompt = "She ___ (work) in a bank.",
                            exerciseHint = "She يعنى he / it، يبقى نزوّد s",
                            expectedAnswer = "works",
                            explanationOnWrong = "مع She بنزوّد s: She works in a bank.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول جملة عن شغلك",
                            bullets = listOf(
                                "اكتب جملة كاملة عن شغلك أو دراستك."
                            ),
                            exercisePrompt = "قول: أنا بشتغل في محل = I ___ in a shop.",
                            exerciseHint = "I معاها الفعل من غير s",
                            expectedAnswer = "work",
                            explanationOnWrong = "مع I الفعل بيفضل زي ما هو: I work in a shop.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u3-l2",
                    title = "النفي والسؤال: don't / doesn't",
                    goalArabic = "تنفي وتسأل في المضارع البسيط باستخدام do و does.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "النفي: I don't work / He doesn't work.",
                                "السؤال: Do you work? / Does he work?",
                                "بعد doesn't و does الفعل بيرجع أصله من غير s."
                            ),
                            exampleEnglish = "He doesn't work on Friday.",
                            exampleArabic = "هو مش بيشتغل يوم الجمعة.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "سؤال وجواب",
                            bullets = listOf(
                                "Do you speak English? Yes, I do.",
                                "Does she live in Cairo? No, she doesn't.",
                                "I don't drink coffee at night."
                            ),
                            exampleEnglish = "Do you speak English?",
                            exampleArabic = "انت بتتكلم إنجليزي؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط النفي الصح",
                            bullets = listOf(
                                "اختار don't أو doesn't."
                            ),
                            exercisePrompt = "He ___ like tea.",
                            exerciseHint = "He يبقى doesn't",
                            expectedAnswer = "doesn't",
                            explanationOnWrong = "مع He بنستخدم doesn't: He doesn't like tea.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "اسأل سؤال",
                            bullets = listOf(
                                "اسأل حد عن شغله."
                            ),
                            exercisePrompt = "اسأل: انت بتشتغل فين؟ = Where ___ you work?",
                            exerciseHint = "you معاها do",
                            expectedAnswer = "do",
                            explanationOnWrong = "مع you بنستخدم do: Where do you work?",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u3-l3",
                    title = "الساعة والوقت",
                    goalArabic = "تقول الساعة وتقول إمتى بتبدأ شغلك.",
                    minutes = 5,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "بنقول الساعة بـ o'clock: at seven o'clock.",
                                "نص الساعة = half past seven (٧:٣٠).",
                                "الربع = a quarter past seven (٧:١٥) / a quarter to eight (٧:٤٥)."
                            ),
                            exampleEnglish = "I start work at half past eight.",
                            exampleArabic = "أنا ببدأ شغل الساعة ٨:٣٠.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "أوقات اليوم",
                            bullets = listOf(
                                "I wake up at six in the morning.",
                                "We have lunch at two in the afternoon.",
                                "The shop closes at nine in the evening."
                            ),
                            exampleEnglish = "The shop closes at nine in the evening.",
                            exampleArabic = "المحل بيقفل الساعة ٩ بالليل.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "اكتب الوقت",
                            bullets = listOf(
                                "اكتب الوقت اللي بين القوسين بالإنجليزي."
                            ),
                            exercisePrompt = "The lesson starts at ___ (٧:٣٠).",
                            exerciseHint = "٧:٣٠ = half past seven",
                            expectedAnswer = "half past seven",
                            explanationOnWrong = "٧:٣٠ بنقولها half past seven.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول ميعادك",
                            bullets = listOf(
                                "قول إنت بتبدأ يومك إمتى."
                            ),
                            exercisePrompt = "I wake up ___ seven. (حط حرف الجر)",
                            exerciseHint = "مع الساعة بنستخدم at",
                            expectedAnswer = "at",
                            explanationOnWrong = "مع الساعة بنستخدم at: at seven.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u3-l4",
                    title = "أيام الأسبوع وحروف الجر",
                    goalArabic = "تستخدم on مع الأيام و in مع الفترات (الصبح / الليل).",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "on مع الأيام: on Monday, on Friday.",
                                "in مع الفترة: in the morning, in the evening.",
                                "at مع الساعة والليل: at night, at seven."
                            ),
                            exampleEnglish = "I have a day off on Friday.",
                            exampleArabic = "عندي أجازة يوم الجمعة.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "أسبوع كامل",
                            bullets = listOf(
                                "On Sunday I visit my family.",
                                "She works from Sunday to Thursday.",
                                "We study English in the evening."
                            ),
                            exampleEnglish = "She works from Sunday to Thursday.",
                            exampleArabic = "هي بتشتغل من الحد للخميس.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط حرف الجر",
                            bullets = listOf(
                                "اختار on / in / at."
                            ),
                            exercisePrompt = "I play football ___ Friday.",
                            exerciseHint = "Friday يوم، يبقى on",
                            expectedAnswer = "on",
                            explanationOnWrong = "الأيام بتاخد on: on Friday.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول يومك",
                            bullets = listOf(
                                "قول إنت بتعمل إيه يوم الجمعة."
                            ),
                            exercisePrompt = "___ Friday I rest at home. (حط حرف الجر)",
                            exerciseHint = "الجمعة يوم",
                            expectedAnswer = "on",
                            explanationOnWrong = "الأيام بتاخد on: On Friday I rest at home.",
                        )
                    )
                )
            )
        ),
        A1Unit(
            id = "a1-u4",
            order = 4,
            title = "الوحدة ٤: سوق وأكل وأرقام",
            summaryArabic = "تشتري وتسأل عن السعر، وتطلب أكل، وتتكلم عن حاجات موجودة في المكان.",
            lessons = listOf(
                A1Lesson(
                    id = "a1-u4-l1",
                    title = "الأرقام والسعر",
                    goalArabic = "تسأل عن السعر وتفهم الأرقام لحد المية.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "السؤال: How much is it?",
                                "الجواب: It's twenty pounds.",
                                "لو أكتر من حاجة: How much are they? They are ten pounds."
                            ),
                            exampleEnglish = "How much is this bag?",
                            exampleArabic = "بكام الشنطة دي؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "أرقام تحتاجها",
                            bullets = listOf(
                                "thirteen = ١٣، thirty = ٣٠، fifteen = ١٥، fifty = ٥٠.",
                                "a hundred = ١٠٠.",
                                "It's fifteen pounds fifty = ١٥ جنيه ونص."
                            ),
                            exampleEnglish = "It's thirty pounds.",
                            exampleArabic = "بـ ٣٠ جنيه.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "اكتب الرقم",
                            bullets = listOf(
                                "اكتب الرقم ٣٠ بالحروف."
                            ),
                            exercisePrompt = "30 = ___",
                            exerciseHint = "مش thirteen، دي thirty",
                            expectedAnswer = "thirty",
                            explanationOnWrong = "٣٠ = thirty، و١٣ = thirteen.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "اسأل عن السعر",
                            bullets = listOf(
                                "اسأل البايع بكام الحاجة."
                            ),
                            exercisePrompt = "How ___ is this shirt?",
                            exerciseHint = "السعر = much",
                            expectedAnswer = "much",
                            explanationOnWrong = "السؤال: How much is this shirt?",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u4-l2",
                    title = "a / an / some",
                    goalArabic = "تستخدم a و an مع الواحد و some مع اللي ميتعدش.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "a قبل الحرف الساكن: a book, a pen.",
                                "an قبل حرف متحرك (a / e / i / o / u): an apple, an egg.",
                                "some مع اللي ميتعدش: some water, some bread."
                            ),
                            exampleEnglish = "I need an apple and some water.",
                            exampleArabic = "محتاج تفاحة وشوية مياه.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "في السوق",
                            bullets = listOf(
                                "I want a kilo of rice.",
                                "Can I have an orange, please?",
                                "We have some milk at home."
                            ),
                            exampleEnglish = "I want a kilo of rice.",
                            exampleArabic = "عايز كيلو رز.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط a أو an",
                            bullets = listOf(
                                "اختار a أو an."
                            ),
                            exercisePrompt = "I eat ___ egg every morning.",
                            exerciseHint = "egg بيبدأ بحرف متحرك e",
                            expectedAnswer = "an",
                            explanationOnWrong = "egg بيبدأ بحرف متحرك، يبقى an egg.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول إنت عايز إيه",
                            bullets = listOf(
                                "قول حاجة واحدة عايز تشتريها."
                            ),
                            exercisePrompt = "I want ___ orange. (حط a أو an)",
                            exerciseHint = "orange بيبدأ بـ o",
                            expectedAnswer = "an",
                            explanationOnWrong = "orange بيبدأ بحرف متحرك: an orange.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u4-l3",
                    title = "اطلب أكل في مطعم",
                    goalArabic = "تطلب أكل بأدب وتسأل عن الحساب.",
                    minutes = 7,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "للطلب بأدب: I'd like a chicken sandwich.",
                                "أو: Can I have a coffee, please?",
                                "الحساب: Can I have the bill, please?"
                            ),
                            exampleEnglish = "I'd like a cup of tea, please.",
                            exampleArabic = "عايز كوباية شاي لو سمحت.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "حوار قصير",
                            bullets = listOf(
                                "Waiter: What would you like?",
                                "You: I'd like a chicken sandwich and some water.",
                                "You: Can I have the bill, please?"
                            ),
                            exampleEnglish = "What would you like?",
                            exampleArabic = "تحب تطلب إيه؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "كمّل الطلب",
                            bullets = listOf(
                                "كمّل الطلب بأدب."
                            ),
                            exercisePrompt = "I would ___ a cup of tea, please.",
                            exerciseHint = "الطلب بأدب = would + like",
                            expectedAnswer = "like",
                            explanationOnWrong = "الطلب بأدب: I would like a cup of tea.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "اطلب الحساب",
                            bullets = listOf(
                                "اطلب الحساب بأدب."
                            ),
                            exercisePrompt = "Can I have the ___ , please? (الحساب)",
                            exerciseHint = "bill",
                            expectedAnswer = "bill",
                            explanationOnWrong = "الحساب = the bill: Can I have the bill, please?",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u4-l4",
                    title = "there is / there are",
                    goalArabic = "تقول فيه إيه في المكان اللي انت فيه.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "there is مع الواحد: There is a bank near here.",
                                "there are مع الجمع: There are two shops.",
                                "النفي: There isn't / There aren't."
                            ),
                            exampleEnglish = "There is a supermarket near my house.",
                            exampleArabic = "فيه سوبر ماركت قريب من بيتي.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "في الحتة",
                            bullets = listOf(
                                "There is a pharmacy on the corner.",
                                "There are three cafes in this street.",
                                "There isn't a bus stop here."
                            ),
                            exampleEnglish = "There are three cafes in this street.",
                            exampleArabic = "فيه ٣ كافيهات في الشارع ده.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "اختار is أو are",
                            bullets = listOf(
                                "اختار is أو are."
                            ),
                            exercisePrompt = "There ___ two banks in my street.",
                            exerciseHint = "two = جمع",
                            expectedAnswer = "are",
                            explanationOnWrong = "مع الجمع بنقول there are: There are two banks.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول فيه إيه عندك",
                            bullets = listOf(
                                "قول فيه إيه في شارعك."
                            ),
                            exercisePrompt = "There ___ a mosque near my house.",
                            exerciseHint = "واحد مفرد",
                            expectedAnswer = "is",
                            explanationOnWrong = "مع المفرد بنقول there is: There is a mosque.",
                        )
                    )
                )
            )
        ),
        A1Unit(
            id = "a1-u5",
            order = 5,
            title = "الوحدة ٥: بيتي وعيلتي",
            summaryArabic = "تتكلم عن عيلتك وبيتك، وتقول حاجة ملكك وفين الحاجة.",
            lessons = listOf(
                A1Lesson(
                    id = "a1-u5-l1",
                    title = "الملكية: my / your / his / her",
                    goalArabic = "تقول إن الحاجة بتاعتك أو بتاعت حد تاني.",
                    minutes = 5,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "my = بتاعي: my phone.",
                                "your = بتاعك، his = بتاعه، her = بتاعها.",
                                "our = بتاعنا، their = بتاعهم."
                            ),
                            exampleEnglish = "Her name is Mona.",
                            exampleArabic = "اسمها منى.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "عيلتي",
                            bullets = listOf(
                                "My father works in a factory.",
                                "His name is Ahmed.",
                                "Our house is near the school."
                            ),
                            exampleEnglish = "Our house is near the school.",
                            exampleArabic = "بيتنا قريب من المدرسة.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط كلمة الملكية",
                            bullets = listOf(
                                "اختار his أو her."
                            ),
                            exercisePrompt = "Mona is my sister. ___ room is big.",
                            exerciseHint = "Mona بنت، يبقى her",
                            expectedAnswer = "her",
                            explanationOnWrong = "Mona بنت، يبقى her room.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول عن أخوك",
                            bullets = listOf(
                                "قول حاجة عن أخوك أو أختك."
                            ),
                            exercisePrompt = "My brother and I love ___ mother. (بتاعتنا)",
                            exerciseHint = "بتاعتنا = our",
                            expectedAnswer = "our",
                            explanationOnWrong = "بتاعتنا = our: our mother.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u5-l2",
                    title = "have / has: عندي وعنده",
                    goalArabic = "تقول إنت عندك إيه، وتستخدم has مع he / she.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "I / You / We / They have: I have two brothers.",
                                "He / She / It has: She has a car.",
                                "النفي: I don't have / He doesn't have."
                            ),
                            exampleEnglish = "I have a small room.",
                            exampleArabic = "عندي أوضة صغيرة.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "عندنا إيه",
                            bullets = listOf(
                                "We have a cat and a dog.",
                                "My father has a motorbike.",
                                "I don't have a laptop."
                            ),
                            exampleEnglish = "My father has a motorbike.",
                            exampleArabic = "بابا عنده موتوسيكل.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "اختار have أو has",
                            bullets = listOf(
                                "اختار الشكل الصح."
                            ),
                            exercisePrompt = "She ___ a big family.",
                            exerciseHint = "She يبقى has",
                            expectedAnswer = "has",
                            explanationOnWrong = "مع She بنقول has: She has a big family.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول عندك إيه",
                            bullets = listOf(
                                "قول عندك إيه في بيتك."
                            ),
                            exercisePrompt = "I ___ a small room.",
                            exerciseHint = "I يبقى have",
                            expectedAnswer = "have",
                            explanationOnWrong = "مع I بنقول have: I have a small room.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u5-l3",
                    title = "فين الحاجة: in / on / under",
                    goalArabic = "توصف مكان الحاجة في البيت.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "in = جوه: in the bag.",
                                "on = على: on the table.",
                                "under = تحت: under the bed."
                            ),
                            exampleEnglish = "The keys are on the table.",
                            exampleArabic = "المفاتيح على الترابيزة.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "في الأوضة",
                            bullets = listOf(
                                "The book is on the desk.",
                                "My shoes are under the bed.",
                                "The milk is in the fridge."
                            ),
                            exampleEnglish = "The milk is in the fridge.",
                            exampleArabic = "اللبن في التلاجة.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط حرف المكان",
                            bullets = listOf(
                                "اختار in / on / under."
                            ),
                            exercisePrompt = "The cat is ___ the table. (تحت)",
                            exerciseHint = "تحت = under",
                            expectedAnswer = "under",
                            explanationOnWrong = "تحت = under: under the table.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول فين الموبايل",
                            bullets = listOf(
                                "قول الموبايل فين."
                            ),
                            exercisePrompt = "My phone is ___ my bag. (جوه)",
                            exerciseHint = "جوه = in",
                            expectedAnswer = "in",
                            explanationOnWrong = "جوه = in: in my bag.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u5-l4",
                    title = "أوض البيت والأثاث",
                    goalArabic = "تسمّي أوض البيت والأثاث وتقول كل أوضة فيها إيه.",
                    minutes = 7,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "كلمات لازم تعرفها",
                            bullets = listOf(
                                "أوض البيت: kitchen, bedroom, bathroom, living room.",
                                "أثاث: bed, table, chair, sofa, fridge.",
                                "السؤال: What is in the kitchen?"
                            ),
                            exampleEnglish = "The kitchen has a table and four chairs.",
                            exampleArabic = "المطبخ فيه ترابيزة و٤ كراسي.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "وصف البيت",
                            bullets = listOf(
                                "There are two bedrooms in my flat.",
                                "The sofa is in the living room.",
                                "We cook in the kitchen."
                            ),
                            exampleEnglish = "There are two bedrooms in my flat.",
                            exampleArabic = "شقتي فيها أوضتين.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "كمّل الكلمة",
                            bullets = listOf(
                                "اكتب اسم الأوضة اللي بنطبخ فيها."
                            ),
                            exercisePrompt = "We cook in the ___ .",
                            exerciseHint = "المطبخ",
                            expectedAnswer = "kitchen",
                            explanationOnWrong = "المطبخ = kitchen.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "اوصف أوضتك",
                            bullets = listOf(
                                "قول إيه اللي في أوضتك."
                            ),
                            exercisePrompt = "In my room there ___ a bed and a desk. (فيه)",
                            exerciseHint = "there is مع المفرد",
                            expectedAnswer = "is",
                            explanationOnWrong = "مع المفرد بنقول there is.",
                        )
                    )
                )
            )
        ),
        A1Unit(
            id = "a1-u6",
            order = 6,
            title = "الوحدة ٦: أسافر وأسأل عن الطريق",
            summaryArabic = "تسأل عن الطريق، وتفهم الإرشادات، وتقول إنت بتعمل إيه دلوقتي.",
            lessons = listOf(
                A1Lesson(
                    id = "a1-u6-l1",
                    title = "can / can't: أقدر",
                    goalArabic = "تقول إنت تقدر تعمل إيه ومتقدرش تعمل إيه.",
                    minutes = 5,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "can + الفعل من غير to: I can swim.",
                                "النفي: I can't drive.",
                                "السؤال: Can you help me?"
                            ),
                            exampleEnglish = "Can you speak English?",
                            exampleArabic = "تقدر تتكلم إنجليزي؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "قدرات",
                            bullets = listOf(
                                "I can swim but I can't drive.",
                                "She can cook very well.",
                                "Can you help me, please?"
                            ),
                            exampleEnglish = "I can swim but I can't drive.",
                            exampleArabic = "أعرف أعوم بس مش بعرف أسوق.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط can أو can't",
                            bullets = listOf(
                                "اختار can أو can't."
                            ),
                            exercisePrompt = "I ___ swim. I never learned.",
                            exerciseHint = "متعلمش، يبقى can't",
                            expectedAnswer = "can't",
                            explanationOnWrong = "لو مش بتعرف تعملها: can't.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول تقدر تعمل إيه",
                            bullets = listOf(
                                "قول حاجة واحدة بتعرف تعملها."
                            ),
                            exercisePrompt = "I can ___ English. (اتكلم)",
                            exerciseHint = "اتكلم = speak",
                            expectedAnswer = "speak",
                            explanationOnWrong = "I can speak English.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u6-l2",
                    title = "إرشادات الطريق",
                    goalArabic = "تفهم وتقول: يمين، شمال، على طول.",
                    minutes = 6,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "Turn right = خد يمين، turn left = خد شمال.",
                                "Go straight = كمّل على طول.",
                                "It's next to the bank = جنب البنك."
                            ),
                            exampleEnglish = "Go straight and turn left.",
                            exampleArabic = "كمّل على طول وخد شمال.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "تسأل وتفهم",
                            bullets = listOf(
                                "Excuse me, where is the station?",
                                "Go straight, then turn right.",
                                "It's next to the pharmacy."
                            ),
                            exampleEnglish = "Excuse me, where is the station?",
                            exampleArabic = "لو سمحت، المحطة فين؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "كمّل الإرشاد",
                            bullets = listOf(
                                "كمّل الجملة بالإنجليزي."
                            ),
                            exercisePrompt = "___ straight to the end of the street.",
                            exerciseHint = "كمّل على طول = go",
                            expectedAnswer = "go",
                            explanationOnWrong = "كمّل على طول = Go straight.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول الاتجاه",
                            bullets = listOf(
                                "قول: خد يمين."
                            ),
                            exercisePrompt = "Turn ___ at the bank. (يمين)",
                            exerciseHint = "يمين = right",
                            expectedAnswer = "right",
                            explanationOnWrong = "خد يمين = Turn right.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u6-l3",
                    title = "المضارع المستمر: بعمل كذا دلوقتي",
                    goalArabic = "تتكلم عن حاجة بتحصل دلوقتي باستخدام am / is / are + ing.",
                    minutes = 7,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "القاعدة",
                            bullets = listOf(
                                "I am going, he is going, they are going.",
                                "بنستخدمه للحاجة اللي بتحصل دلوقتي.",
                                "السؤال: What are you doing?"
                            ),
                            exampleEnglish = "I am waiting for the bus.",
                            exampleArabic = "أنا مستني الأتوبيس.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "دلوقتي",
                            bullets = listOf(
                                "She is reading a book now.",
                                "We are going to the market.",
                                "They are not working today."
                            ),
                            exampleEnglish = "What are you doing now?",
                            exampleArabic = "بتعمل إيه دلوقتي؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "حط الفعل الصح",
                            bullets = listOf(
                                "كمّل بـ ing."
                            ),
                            exercisePrompt = "He is ___ (watch) TV now.",
                            exerciseHint = "watch + ing = watching",
                            expectedAnswer = "watching",
                            explanationOnWrong = "watch بتبقى watching.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "قول بتعمل إيه دلوقتي",
                            bullets = listOf(
                                "قول بتعمل إيه دلوقتي."
                            ),
                            exercisePrompt = "I am ___ English now. (بدرس)",
                            exerciseHint = "بدرس = studying",
                            expectedAnswer = "studying",
                            explanationOnWrong = "I am studying English now.",
                        )
                    )
                ),
                A1Lesson(
                    id = "a1-u6-l4",
                    title = "أسافر: تذاكر ومطار وقطر",
                    goalArabic = "تتكلم عن السفر وتشتري تذكرة.",
                    minutes = 7,
                    slides = listOf(
                        A1Slide(
                            kind = A1SlideKind.RULE,
                            title = "كلمات السفر",
                            bullets = listOf(
                                "ticket = تذكرة، train = قطر، plane = طيارة.",
                                "I want a ticket to Cairo.",
                                "What time does the train leave?"
                            ),
                            exampleEnglish = "I want a ticket to Alexandria, please.",
                            exampleArabic = "عايز تذكرة للإسكندرية لو سمحت.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXAMPLE,
                            title = "في المحطة",
                            bullets = listOf(
                                "The train leaves at nine.",
                                "How much is the ticket?",
                                "I am travelling to Cairo tomorrow."
                            ),
                            exampleEnglish = "What time does the train leave?",
                            exampleArabic = "القطر بيقوم الساعة كام؟",
                        ),
                        A1Slide(
                            kind = A1SlideKind.EXERCISE,
                            title = "كمّل الطلب",
                            bullets = listOf(
                                "اطلب تذكرة."
                            ),
                            exercisePrompt = "I want a ___ to Cairo, please. (تذكرة)",
                            exerciseHint = "تذكرة = ticket",
                            expectedAnswer = "ticket",
                            explanationOnWrong = "تذكرة = ticket.",
                        ),
                        A1Slide(
                            kind = A1SlideKind.SPEAK,
                            title = "اسأل عن الميعاد",
                            bullets = listOf(
                                "اسأل القطر بيقوم إمتى."
                            ),
                            exercisePrompt = "What ___ does the train leave?",
                            exerciseHint = "السؤال عن الوقت = time",
                            expectedAnswer = "time",
                            explanationOnWrong = "What time does the train leave?",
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
