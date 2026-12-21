# نطاقات إنجليزي تالتة ثانوي — الترم الأول (٦ وحدات)

المصدر: كتاب الطالب الرسمي
https://elearnningcontent.blob.core.windows.net/elearnningcontent/2026_2027/Secondry/Secondry3/Term1/StudentBook/English_language_Sec3_tr1.pdf

المصدر لكل وحدة مكتوب في حقل `sourceBook` جوه ملفها (رابط الكتاب + رقم صفحة بداية الوحدة).

## من فين جه كل حقل
- `title`: فهرس الكتاب (Contents).
- `objectives`: عمود Target Skills في جدول Scope and Sequence.
- `rules`: عمود Grammar Focus (نص المنهج الرسمي).
- `facts`: الموضوع + Core Values + Life Skills من نفس الجدول.
- `textExcerpt`: نص الوحدة من الكتاب.
- `vocabulary`: **فاضي عن قصد** — تمارين الكتاب بتعرض الكلمات والتعريفات في عمودين مبعوجين
  (matching)، فأي ربط صفّي بينهم بيطلع معاني غلط. ممنوع أشحن معاني مخمّنة.

## الحالة لكل وحدة
| الوحدة | العنوان | نص الوحدة | ملاحظة |
|---|---|---|---|
| ١ | Inside the World of Care | كامل (٦٠٠٠ حرف) | جاهزة |
| ٢ | The Power of Machines | كامل (٤٤٠٠ حرف) | جاهزة |
| ٣ | Protect Nature, Protect Future | مش متاح | ناقصها نص + مفردات |
| ٤ | Marine Life | مش متاح | ناقصها نص + مفردات |
| ٥ | From Muscles to Mindset | مش متاح | ناقصها نص + مفردات |
| ٦ | Let's Hang Out! | مش متاح | ناقصها نص + مفردات |

## ليه ٣ و٤ و٦ ناقصة
الساندبوكس بيقرأ أول ٥٠ ألف حرف بس من كل PDF (مفيش تنزيل كامل ولا pdftotext هنا). المعاينة دي
بتغطي المقدمة وجدول المنهج والوحدتين الأولى والتانية، وبتقف قبل الوحدة الثالثة. الوحدات ٣–٦
`reviewNeeded: true` لحد ما `tools/build_curriculum.py` يشتغل على الكتاب الكامل في CI وينتج
النص والمفردات.

## بعد الرفع
```
python3 tools/build_curriculum.py --out app/src/main/assets/curriculum
GEMINI_API_KEY=... python3 tools/qa_games.py --map app/src/main/assets/curriculum/map.json --min-pass 0.95
```
تقرير `qa_report.json` هيقول نسبة القبول لكل وحدة؛ الوحدات اللي نسبتها واطية هي اللي محتاجة
النص الكامل.
