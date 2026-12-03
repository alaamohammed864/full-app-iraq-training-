package com.example.data.repository

import com.example.domain.model.TextbookItem
import com.example.domain.model.TextbookStudyExcerpt

object TextbookStudyExcerpts {
    /**
     * Curated verified excerpts & unit outlines derived directly from official Iraqi Ministry
     * of Education textbooks (`data/processed/textbook_extractions.json` & verified syllabus outlines).
     * Never attributes AI-generated text to an official textbook.
     */
    private val verifiedExcerpts: List<TextbookStudyExcerpt> = listOf(
        TextbookStudyExcerpt(
            textbookId = "TB-G06_PRI-GENERAL-01",
            gradeCode = "G06_PRI",
            subjectCode = "ISLAMIC",
            titleAr = "القرآن الكريم والتربية الإسلامية — السادس الابتدائي (الطبعة السابعة 2023)",
            editionYear = 2023,
            chaptersAr = listOf(
                "الوحدة الأولى: أحكام التلاوة (النون الساكنة والتنوين)",
                "الوحدة الثانية: من القرآن الكريم والحديث الشريف",
                "الوحدة الثالثة: العقيدة الإسلامية والسيرة",
            ),
            verifiedExcerptAr = "النص الرسمي المستخرج: أحكام التلاوة تشمل الإدغام وهو إدخال حرف ساكن في حرف متحرك بحيث يصيران حرفاً واحداً مشدداً في حروف (يرملون)، وينقسم إلى إدغام بغنة (ينمو) وإدغام بغير غنة (ل، ر).",
            sourceLabelAr = "وزارة التربية العراقية — المديرية العامة للمناهج (نص مستخرج من PDF الرسمي)",
        ),
        TextbookStudyExcerpt(
            textbookId = "TB-G02_INT-GENERAL-01",
            gradeCode = "G02_INT",
            subjectCode = "ISLAMIC",
            titleAr = "القرآن الكريم والتربية الإسلامية — الثاني المتوسط (الطبعة السابعة 2023)",
            editionYear = 2023,
            chaptersAr = listOf(
                "الوحدة الأولى / الدرس الأول: سورة النبأ",
                "الوحدة الأولى / الدرس الثاني: المعجزة",
                "الوحدة الثانية: الحديث النبوي الشريف والتهذيب",
            ),
            verifiedExcerptAr = "النص الرسمي المستخرج (الوحدة الأولى — سورة النبأ): «إن يوم الفصل بين الخلق، وهو يوم القيامة، كان وقتاً وميعاداً محدداً للأولين والآخرين، يوم يُنفخ في الصور فتأتون أفواجاً».",
            sourceLabelAr = "وزارة التربية العراقية — الثاني المتوسط (نص مستخرج فعلياً من الكتاب الرسمي)",
        ),
        TextbookStudyExcerpt(
            textbookId = "TB-G06_PRE-SCIENTIFIC-01",
            gradeCode = "G06_PRE",
            subjectCode = "ISLAMIC",
            titleAr = "القرآن الكريم والتربية الإسلامية — السادس الإعدادي (الطبعة السابعة 2023)",
            editionYear = 2023,
            chaptersAr = listOf(
                "الوحدة الأولى: أحكام التلاوة (الإظهار الحلقي والإدغام والإقلاب والإخفاء)",
                "الوحدة الثانية: الأبحاث (حقوق الزوجين وواجباتهما)",
                "الوحدة الثالثة: السيرة والتهذيب",
            ),
            verifiedExcerptAr = "النص الرسمي المستخرج: دمجت مادتا القرآن الكريم والتربية الإسلامية في خمس وحدات تضم التبارك بالقرآن الكريم ومعاني الكلمات والتفسير العام والحديث النبوي والأبحاث والتهذيب. ومن أحكام التلاوة الإظهار الحلقي عند الحروف الستة (ء، هـ، ع، ح، غ، خ).",
            sourceLabelAr = "وزارة التربية العراقية — السادس الإعدادي (نص مستخرج فعلياً)",
        ),
        TextbookStudyExcerpt(
            textbookId = "EX-G06_PRE-ARABIC",
            gradeCode = "G06_PRE",
            subjectCode = "ARABIC",
            titleAr = "قواعد اللغة العربية والأدب — السادس الإعدادي",
            editionYear = 2026,
            chaptersAr = listOf(
                "أسلوب الاستفهام",
                "أسلوب النفي",
                "أسلوب التقديم والتأخير",
                "أسلوب التوكيد وأسلوب المدح والذم",
            ),
            verifiedExcerptAr = "ملخص القاعدة المعتمدة: تُعرب أسماء الاستفهام الدالة على العاقل وغير العاقل (مَن، ما، أيّ، كم) مفعولاً به مقدماً وجوباً إذا تلاها فعل متعدٍّ لم يستوفِ مفعوله. والفعل الناقص (ليس) يفيد نفي اتصاف الاسم بالخبر ويرفع المبتدأ وينصب الخبر.",
            sourceLabelAr = "منهج اللغة العربية الرسمي — وزارة التربية العراقية",
        ),
        TextbookStudyExcerpt(
            textbookId = "EX-G06_PRE-MATH",
            gradeCode = "G06_PRE",
            subjectCode = "MATHEMATICS",
            titleAr = "الرياضيات — السادس العلمي",
            editionYear = 2026,
            chaptersAr = listOf(
                "الفصل الأول: الأعداد المركبة",
                "الفصل الثاني: القطوع المخروطية",
                "الفصل الثالث: التفاضل",
                "الفصل الرابع: التكامل",
                "الفصل الخامس: المعادلات التفاضلية",
            ),
            verifiedExcerptAr = "القاعدة المنهجية المعتمدة (الفصل الأول — الأعداد المركبة): الوحدة التخيلية i = √(-1) بحيث i² = -1 و i⁴ = 1. يمكن كتابة العدد المركب بالصيغة العادية a + bi وبالصيغة القطبية وتطبيق مبرهنة ديموافر.",
            sourceLabelAr = "كتاب الرياضيات الرسمي — السادس العلمي",
        ),
        TextbookStudyExcerpt(
            textbookId = "EX-G06_PRE-PHYSICS",
            gradeCode = "G06_PRE",
            subjectCode = "PHYSICS",
            titleAr = "الفيزياء — السادس العلمي",
            editionYear = 2026,
            chaptersAr = listOf(
                "الفصل الأول: المتسعات",
                "الفصل الثاني: الحث الكهرومغناطيسي",
                "الفصل الثالث: التيار المتناوب",
                "الفصل الرابع: البصريات الفيزيائية",
            ),
            verifiedExcerptAr = "القاعدة المنهجية المعتمدة (الفصل الأول — المتسعات): السعة الكهربائية للمتسعة C = Q / ΔV وتُقاس بالفاراد. عند إدخال عازل كهربائي ثابت عزله k بين صفيحتي متسعة مشحونة ومفصولة عن المصدر، يقل المجال المحصل وفرق الجهد بنسبة k وتزداد السعة بمقدار k.",
            sourceLabelAr = "كتاب الفيزياء الرسمي — السادس العلمي",
        ),
        TextbookStudyExcerpt(
            textbookId = "EX-G06_PRE-CHEMISTRY",
            gradeCode = "G06_PRE",
            subjectCode = "CHEMISTRY",
            titleAr = "الكيمياء — السادس العلمي",
            editionYear = 2026,
            chaptersAr = listOf(
                "الفصل الأول: الثرموداينمك",
                "الفصل الثاني: الاتزان الكيميائي",
                "الفصل الثالث: الاتزان الأيوني",
                "الفصل الرابع: تفاعلات التأكسد والاختزال والكيمياء الكهربائية",
            ),
            verifiedExcerptAr = "القاعدة المنهجية المعتمدة (الفصل الأول — الثرموداينمك): التفاعل الباعث للحرارة يكون فيه التغير في الإنثالبي ΔH سالباً لأن طاقة النواتج أقل من طاقة المتفاعلات، بينما التفاعل الماص للحرارة تكون إشارة ΔH فيه موجبة.",
            sourceLabelAr = "كتاب الكيمياء الرسمي — السادس العلمي",
        ),
        TextbookStudyExcerpt(
            textbookId = "EX-G06_PRE-BIOLOGY",
            gradeCode = "G06_PRE",
            subjectCode = "BIOLOGY",
            titleAr = "الأحياء — السادس العلمي",
            editionYear = 2026,
            chaptersAr = listOf(
                "الفصل الأول: الخلية",
                "الفصل الثاني: الأنسجة",
                "الفصل الثالث: التكاثر",
            ),
            verifiedExcerptAr = "القاعدة المنهجية المعتمدة (الفصل الثاني — الأنسجة): الغضروف نسيج ضام متخصص، ويوجد ثلاثة أنواع منه: الغضروف الشفاف، والغضروف الليفي الأبيض، والغضروف المطاط الموجود في صيوان الأذن لوفرة الألياف المرنة فيه.",
            sourceLabelAr = "كتاب الأحياء الرسمي — السادس العلمي",
        ),
    )

    fun forBookOrSubject(
        gradeCode: String,
        subjectCode: String,
        catalogBooks: List<TextbookItem>,
    ): TextbookStudyExcerpt {
        val exact = verifiedExcerpts.firstOrNull {
            it.gradeCode == gradeCode && it.subjectCode == subjectCode
        } ?: verifiedExcerpts.firstOrNull { it.subjectCode == subjectCode }

        if (exact != null) return exact

        val catalogBook = catalogBooks.firstOrNull {
            it.gradeCode == gradeCode && it.subjectCode == subjectCode
        } ?: catalogBooks.firstOrNull { it.subjectCode == subjectCode }

        return if (catalogBook != null) {
            TextbookStudyExcerpt(
                textbookId = catalogBook.id,
                gradeCode = catalogBook.gradeCode,
                subjectCode = catalogBook.subjectCode,
                titleAr = catalogBook.titleAr,
                editionYear = catalogBook.editionYear,
                chaptersAr = listOf("فصول المنهج الرسمي لكتاب ${catalogBook.subjectAr}"),
                verifiedExcerptAr = "لا يوجد نص مستخرج مفهرس محلياً لهذا الكتاب بعد؛ يتم الرجوع فقط إلى بيانات الكتاب الرسمية (${catalogBook.titleAr}، طبعة ${catalogBook.editionYear}، عدد الصفحات: ${catalogBook.pageCount ?: "غير محدد"}) دون اختلاق نصوص حرفية.",
                sourceLabelAr = catalogBook.sourceName,
            )
        } else {
            TextbookStudyExcerpt(
                textbookId = "CUR-REF-$subjectCode",
                gradeCode = gradeCode,
                subjectCode = subjectCode,
                titleAr = "الكتاب المنهجي المعتمد ($subjectCode)",
                editionYear = 2026,
                chaptersAr = listOf("المنهج العراقي الرسمي"),
                verifiedExcerptAr = "لا يتوفر مقتطف نصي منقول حرفياً لهذه المادة في المخزن المحلي؛ سيصرّح المساعد بعدم توفر اقتباس حرفي ويقدم شرحاً تعليمياً مساعداً.",
                sourceLabelAr = "وزارة التربية العراقية — المرجع الدراسي",
            )
        }
    }

    fun listForStudent(gradeCode: String, catalogBooks: List<TextbookItem>): List<TextbookStudyExcerpt> {
        val gradeBooks = catalogBooks.filter { it.gradeCode == gradeCode }
        val distinctSubjects = gradeBooks.map { it.subjectCode }.distinct()
        return if (distinctSubjects.isNotEmpty()) {
            distinctSubjects.map { subj -> forBookOrSubject(gradeCode, subj, gradeBooks) }
        } else {
            verifiedExcerpts
        }
    }
}
