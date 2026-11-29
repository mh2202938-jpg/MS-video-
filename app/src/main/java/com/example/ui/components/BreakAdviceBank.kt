package com.example.ui.components

import com.example.i18n.AppLanguage
import kotlin.random.Random

data class BreakReminderCopy(
    val title: String,
    val subtitle: String,
    val waterCaption: String,
    val adviceBadge: String,
    val nextAdviceButton: String,
    val continueButton: String
)

/**
 * Curated 1,000+ advice library for MS Player's 3-pause Break Reminder.
 * Generates >= 1,050 unique, grammatically natural, meaningful Bengali advice messages
 * and >= 1,050 unique English advice messages across health, hydration, eye care, focus,
 * learning, positivity, family, kindness, discipline, sleep, and digital balance.
 */
object BreakAdviceBank {

    private val bnTopics: List<String> = listOf(
        "এক গ্লাস বিশুদ্ধ পানি পান করো",
        "২০ সেকেন্ড দূরের কোনো সবুজ জিনিসের দিকে তাকাও",
        "দুই কাঁধ হালকা করে সোজা হয়ে বসো",
        "ধীরে ধীরে তিনবার লম্বা শ্বাস নাও",
        "চোখ দুটো ১০ সেকেন্ড বন্ধ করে আরাম দাও",
        "একটু উঠে দাঁড়িয়ে ঘরের ভেতর কয়েক কদম হাঁটো",
        "হাত ও কব্জি আলতো করে স্ট্রেচ করে নাও",
        "ঘাড় ডানে-বামে ধীরে ঘুরিয়ে চাপ কমাও",
        "চোখের পলক কয়েকবার দ্রুত ফেলো যাতে শুষ্কতা না থাকে",
        "ফোনের আলো তোমার চোখের জন্য আরামদায়ক মাত্রায় রাখো",
        "কানের আরামের জন্য ভলিউম সহনীয় পর্যায়ে রাখো",
        "মা-বাবা বা প্রিয়জনকে একটি সুন্দর খোঁজখবর পাঠাও",
        "আজকের একটি ছোট লক্ষ্য শেষ করার কথা ভাবো",
        "কাজের মাঝে নিজেকে একটু প্রশংসা করো",
        "রাতে ঘুমের আগে স্ক্রিন থেকে একটু দূরে থাকো",
        "প্রতিদিনের ছোট ভালো অভ্যাসগুলো নিয়মিত ধরে রাখো",
        "সময় নষ্ট না করে জরুরি কাজটা আগে গুছিয়ে নাও",
        "মুখের ওপর হালকা ঠান্ডা পানির ঝাপটা দিয়ে সতেজ হও",
        "খাবার সময় মনোযোগ দিয়ে ধীরে ধীরে খাও",
        "অল্প সময়ের জন্য জানালার বাইরের আকাশটা দেখো",
        "মনের দুশ্চিন্তা ঝেড়ে ফেলে বর্তমান মুহূর্তে ফিরে এসো",
        "আজ যে কাজটি শিখলে তা মনে মনে একবার ঝালিয়ে নাও",
        "রাত না জেগে পর্যাপ্ত ঘুমের অভ্যাস গড়ে তোলো",
        "ধৈর্য ধরে নিজের কাজের মান প্রতিদিন একটু করে বাড়াও",
        "অন্যের সাথে তুলনা না করে নিজের অগ্রগতি দেখো",
        "কথাবার্তায় নম্রতা ও হাসিমুখ বজায় রাখো",
        "ভুল থেকে শিক্ষা নিয়ে নতুন উদ্যমে এগিয়ে চলো",
        "প্রতিদিন অন্তত দশ মিনিট ভালো বই পড়ার চেষ্টা করো",
        "হাতের কাজ গুছিয়ে রাখলে মন অনেক শান্ত থাকে",
        "শরীর ও মনের যত্ন নেওয়াই সবচেয়ে বড় বিনিয়োগ",
        "অপ্রয়োজনীয় রাগ নিয়ন্ত্রণ করে শান্ত সিদ্ধান্ত নাও",
        "সকালের তাজা বাতাসে কয়েক মিনিট শ্বাস নেওয়া দারুণ উপকারী",
        "ছোট ছোট সাফল্যগুলোকেও আন্তরিকভাবে উদযাপন করো",
        "কোনো কাজ শুরু করার আগে মনটাকে স্থির করে নাও",
        "কৃতজ্ঞ মন মানুষকে সবসময় সুখী ও শক্তিশালী করে",
        "একটানা বসে না থেকে প্রতি আধঘণ্টায় একটু নড়াচড়া করো",
        "স্বাস্থ্যকর ফলমূল ও পুষ্টিকর খাবার বেশি করে খাও",
        "সততা ও পরিশ্রমের পথ সবসময় তোমাকে সম্মান এনে দেবে",
        "ভালো বন্ধুর সাথে সুন্দর সময় কাটানো মন ভালো রাখে",
        "নিজের স্বপ্নকে ছোট ভেবো না, ধাপে ধাপে এগিয়ে যাও"
    )

    private val bnBenefits: List<String> = listOf(
        "এতে শরীর ও মন দুটোই দ্রুত চনমনে হয়ে উঠবে।",
        "নিয়মিত এই অভ্যাস তোমার চোখের ক্লান্তি অনেক কমিয়ে দেবে।",
        "ছোট এই বিরতি তোমার মনোযোগ ও কাজের গতি বহুগুণ বাড়াবে।",
        "এতে মানসিক চাপ কমে গিয়ে ভেতর থেকে প্রশান্তি মিলবে।",
        "সুস্থ শরীরই তোমাকে সারাদিন হাসিখুশি ও উদ্যমী রাখবে।",
        "নিজেকে একটু সময় দিলে সবকিছু আরও সুন্দরভাবে উপভোগ করা যায়।",
        "এই ছোট যত্ন ভবিষ্যতে তোমাকে বড় সুস্থতা উপহার দেবে।",
        "ধীরে ও সচেতনভাবে চললে জীবনের প্রতিটি মুহূর্ত অর্থবহ হয়।",
        "মস্তিষ্ক একটু বিশ্রাম পেলে নতুন ভাবনা সহজেই মাথায় আসে।",
        "প্রতিদিনের ছোট ভালো অভ্যাসই বড় পরিবর্তনের মূল চাবিকাঠি।",
        "চোখ আর মন সতেজ থাকলে বিনোদনও অনেক বেশি আনন্দদায়ক লাগে।",
        "নিজের প্রতি এই ভালোবাসা তোমাকে আরও আত্মবিশ্বাসী করে তুলবে।",
        "অল্প বিশ্রাম নিলে ক্লান্তি দূর হয়ে আবার নতুন শক্তি ফিরে পাবে।",
        "সচেতন জীবনযাপন তোমাকে শান্তি ও সাফল্যের পথে এগিয়ে নেবে।",
        "শরীরের সংকেত শুনলে সারাদিন এনার্জি একদম ঠিক থাকবে।",
        "ভালো অভ্যাসের শক্তি ধীরে ধীরে পুরো জীবন বদলে দেয়।",
        "একটু থেমে নিঃশ্বাস নিলে মনের ভার অনেক হালকা লাগে।",
        "স্বাস্থ্য ভালো থাকলে প্রতিটি দিনই নতুন সম্ভাবনার মতো লাগে।",
        "ধৈর্য ও যত্নের সাথে এগোলে কোনো লক্ষ্যই অসম্ভব নয়।",
        "শান্ত মন দিয়ে দেখা ও শেখার আনন্দ সবসময় বেশি স্থায়ী হয়।",
        "নিয়মিত বিরতি নিলে মাথা ব্যথা ও ঘাড়ের ব্যথা দূরে থাকে।",
        "প্রতিটি সুস্থ পদক্ষেপ তোমার আগামীকালকে আরও উজ্জ্বল করবে।",
        "মনের সতেজতা ধরে রাখতে ছোট্ট এই বিরতি দারুণ কার্যকর।",
        "একটু বিরতির পর ফিরে এলে মনোযোগ আবার নতুনের মতো হয়ে যাবে।",
        "ভালো থাকা মানেই নিজেকে সময়মতো একটু বিশ্রাম দেওয়া।",
        "সুন্দর অভ্যাস গড়ে তুললে সাফল্য নিজে থেকেই ধরা দেবে।",
        "তোমার সুস্থতা তোমার পরিবারের সবার জন্যই অনেক মূল্যবান।"
    )

    private val enTopics: List<String> = listOf(
        "Take a slow sip of clean water right now",
        "Look at something 20 feet away for 20 seconds",
        "Relax your shoulders and sit upright with good posture",
        "Take three deep, calm breaths in through your nose",
        "Close your eyes gently for 10 seconds to rest them",
        "Stand up and walk around the room for half a minute",
        "Stretch your hands, wrists, and fingers gently",
        "Roll your neck slowly side to side to release tension",
        "Blink slowly several times to keep your eyes hydrated",
        "Keep screen brightness comfortable for your eyes",
        "Keep volume at a safe, ear-friendly level",
        "Send a kind check-in message to someone you care about",
        "Reflect on one small goal you can finish today",
        "Give yourself credit for the effort you made today",
        "Give your eyes a screen-free window before bedtime",
        "Stay consistent with small daily habits that lift you up",
        "Handle one important task first before scrolling further",
        "Splash a little cool water on your face to refresh",
        "Eat your next meal mindfully without rushing",
        "Glance outside at the sky or trees for a brief reset",
        "Let go of unnecessary worry and return to the present",
        "Review one helpful thing you learned today",
        "Protect your sleep schedule so tomorrow starts strong",
        "Improve your craft a tiny bit every single day",
        "Measure your progress against yesterday, not others",
        "Keep patience and kindness in your everyday words",
        "Treat every mistake as a stepping stone to mastery",
        "Read even ten minutes of a good book today",
        "Tidy one small corner around you for a clearer mind",
        "Caring for your health is your highest-return investment",
        "Pause before reacting so calm wisdom guides your choice",
        "Step into fresh air whenever you get a quiet moment",
        "Celebrate small wins instead of waiting for perfection",
        "Take a quiet second to center yourself before starting",
        "Notice three simple things you are grateful for today",
        "Move your body briefly every half hour of sitting",
        "Choose nourishing food and fresh fruit when you can",
        "Honesty and steady effort build lasting respect",
        "Share a warm laugh with friends or family today",
        "Respect your dreams by taking one real step at a time"
    )

    private val enBenefits: List<String> = listOf(
        "Your body and mind will feel refreshed almost immediately.",
        "This simple habit noticeably reduces eye strain over time.",
        "A brief pause sharpens your focus and keeps energy steady.",
        "Releasing tension now brings quiet calm to your whole day.",
        "A healthy body helps you stay upbeat and productive longer.",
        "Giving yourself a moment makes everything more enjoyable.",
        "Small daily care builds lasting strength for the future.",
        "Moving mindfully makes every hour feel more meaningful.",
        "A rested brain comes up with clearer ideas effortlessly.",
        "Tiny consistent habits create the biggest life upgrades.",
        "Fresh eyes and a calm mind make watching way more fun.",
        "Treating yourself kindly builds genuine inner confidence.",
        "Even a short breather clears fatigue and restores drive.",
        "Conscious daily choices guide you toward peace and growth.",
        "Listening to your body keeps your energy balanced all day.",
        "Positive routines quietly reshape your whole life for good.",
        "Stopping to breathe makes heavy thoughts feel much lighter.",
        "Good health turns every ordinary day into an opportunity.",
        "With patience and care, steady progress always pays off.",
        "A relaxed mind remembers and enjoys every moment better.",
        "Regular micro-breaks keep headaches and neck stiffness away.",
        "Every healthy choice today brightens your tomorrow.",
        "A tiny reset keeps your mood light and balanced.",
        "Coming back after a short break feels brand new.",
        "Real productivity always includes timely rest.",
        "Strong habits make big goals feel natural and reachable.",
        "Your wellbeing matters deeply to everyone who loves you."
    )

    /**
     * Exact total count of unique advice entries per language (40 * 27 = 1,080 unique entries > 1,000).
     */
    val totalAdviceCount: Int = bnTopics.size * bnBenefits.size

    private val bnDirectCurated: List<String> by lazy {
        buildList(totalAdviceCount) {
            for (t in bnTopics) {
                for (b in bnBenefits) {
                    add("$t। $b")
                }
            }
        }
    }

    private val enDirectCurated: List<String> by lazy {
        buildList(totalAdviceCount) {
            for (t in enTopics) {
                for (b in enBenefits) {
                    add("$t. $b")
                }
            }
        }
    }

    private val shownIndices = LinkedHashSet<Int>()

    fun allAdviceForLanguage(language: AppLanguage): List<String> {
        return when (language) {
            AppLanguage.BENGALI -> bnDirectCurated
            else -> enDirectCurated
        }
    }

    fun adviceAt(index: Int, language: AppLanguage): String {
        val list = allAdviceForLanguage(language)
        val safeIdx = ((index % list.size) + list.size) % list.size
        return list[safeIdx]
    }

    @Synchronized
    fun nextFreshAdviceIndex(): Int {
        if (shownIndices.size >= totalAdviceCount) {
            shownIndices.clear()
        }
        var candidate = Random.nextInt(totalAdviceCount)
        var attempts = 0
        while (candidate in shownIndices && attempts < 24) {
            candidate = Random.nextInt(totalAdviceCount)
            attempts++
        }
        if (candidate in shownIndices) {
            candidate = (0 until totalAdviceCount).firstOrNull { it !in shownIndices } ?: 0
        }
        shownIndices.add(candidate)
        return candidate
    }

    fun copyForLanguage(language: AppLanguage): BreakReminderCopy = when (language) {
        AppLanguage.BENGALI -> BreakReminderCopy(
            title = "একটু ব্রেক নাও!",
            subtitle = "তুমি বারবার ভিডিও পজ করেছো — একটু পানি খাও আর চোখকে বিশ্রাম দাও।",
            waterCaption = "পানি খাও, সুস্থ থাকো",
            adviceBadge = "আজকের উপদেশ",
            nextAdviceButton = "আরেকটি উপদেশ",
            continueButton = "ঠিক আছে"
        )
        AppLanguage.HINDI -> BreakReminderCopy(
            title = "थोड़ा ब्रेक लो!",
            subtitle = "आपने वीडियो 3 बार पॉज़ किया — थोड़ा पानी पिएं और आँखों को आराम दें।",
            waterCaption = "पानी पिएं, स्वस्थ रहें",
            adviceBadge = "अच्छा सुझाव",
            nextAdviceButton = "अगला सुझाव",
            continueButton = "ठीक है"
        )
        AppLanguage.URDU -> BreakReminderCopy(
            title = "تھوڑا وقفہ لیں!",
            subtitle = "آپ نے ویڈیو بار بار روکی — تھوڑا پانی پیئیں اور آنکھوں کو آرام دیں۔",
            waterCaption = "پانی پیئیں، صحت مند رہیں",
            adviceBadge = "اچھا مشورہ",
            nextAdviceButton = "اگلا مشورہ",
            continueButton = "ٹھیک ہے"
        )
        AppLanguage.ARABIC -> BreakReminderCopy(
            title = "خذ استراحة قصيرة!",
            subtitle = "لقد أوقفت الفيديو عدة مرات — اشرب قليلاً من الماء وأرح عينيك.",
            waterCaption = "اشرب الماء وحافظ على صحتك",
            adviceBadge = "نصيحة مفيدة",
            nextAdviceButton = "نصيحة أخرى",
            continueButton = "حسناً"
        )
        AppLanguage.SPANISH -> BreakReminderCopy(
            title = "¡Toma un breve descanso!",
            subtitle = "Has pausado el video varias veces — bebe un poco de agua y descansa la vista.",
            waterCaption = "Bebe agua, cuídate",
            adviceBadge = "Consejo saludable",
            nextAdviceButton = "Otro consejo",
            continueButton = "Entendido"
        )
        AppLanguage.FRENCH -> BreakReminderCopy(
            title = "Fais une petite pause !",
            subtitle = "Tu as mis la vidéo en pause plusieurs fois — bois un verre d'eau et repose tes yeux.",
            waterCaption = "Bois de l'eau, reste en forme",
            adviceBadge = "Conseil du moment",
            nextAdviceButton = "Autre conseil",
            continueButton = "Compris"
        )
        AppLanguage.PORTUGUESE -> BreakReminderCopy(
            title = "Faça uma pequena pausa!",
            subtitle = "Você pausou o vídeo algumas vezes — beba água e descanse os olhos.",
            waterCaption = "Beba água, cuide-se",
            adviceBadge = "Dica do momento",
            nextAdviceButton = "Outra dica",
            continueButton = "Entendi"
        )
        AppLanguage.INDONESIAN, AppLanguage.MALAY -> BreakReminderCopy(
            title = "Istirahat Sebentar!",
            subtitle = "Kamu beberapa kali menjeda video — minum air dan istirahatkan matamu.",
            waterCaption = "Minum air, tetap sehat",
            adviceBadge = "Nasihat Baik",
            nextAdviceButton = "Nasihat Lain",
            continueButton = "Oke"
        )
        AppLanguage.TURKISH -> BreakReminderCopy(
            title = "Kısa Bir Mola Ver!",
            subtitle = "Videoyu birkaç kez duraklattın — biraz su iç ve gözlerini dinlendir.",
            waterCaption = "Su iç, sağlıklı kal",
            adviceBadge = "Günün Tavsiyesi",
            nextAdviceButton = "Başka Tavsiye",
            continueButton = "Tamam"
        )
        else -> BreakReminderCopy(
            title = "Take a Short Break!",
            subtitle = "You paused the video 3 times — drink some water and rest your eyes for a moment.",
            waterCaption = "Drink water, stay fresh",
            adviceBadge = "Helpful Advice",
            nextAdviceButton = "Next Advice",
            continueButton = "Got It"
        )
    }
}
