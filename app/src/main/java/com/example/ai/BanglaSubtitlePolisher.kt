package com.example.ai

/**
 * Smart conversational cinema subtitle normalizer & Bangla post-processor.
 *
 * 1. Direct Smart Cinema Bangla (`tryDirectSmartBangla`): instantly converts high-frequency
 *    movie/anime/drama expressions into crisp, natural Dhaka/Kolkata cinema Bangla (`চলিত ভাষা`)
 *    instead of awkward literal machine translations (e.g. "What the hell?!" -> "এসব কী হচ্ছে?!").
 * 2. Pre-translation normalization (`prepareSourceForTranslation`): cleans HTML/ASS tags,
 *    musical symbols, slang contractions, and anime/fantasy mythology terms (e.g., "a god",
 *    "sun god", "gods" -> "a deity", "sun deity", "deities") so neural translation produces
 *    contextually accurate "দেবতা" instead of misusing "আল্লাহ".
 * 3. Post-translation polishing (`polishTranslatedSubtitle`): uses strict Bengali word-boundary
 *    rules (never mangling conjugated verbs like "বলছেন" into "বলছোন"), fixes classifiers
 *    ("একজন দেবতা", "কোনো দেবতার"), corrects yes/no "কি" vs "কী", removes glitchy punctuation
 *    and duplicate words, and balances lines for mobile screens.
 */
object BanglaSubtitlePolisher {

    private val htmlTagRegex = Regex("<[^>]+>")
    private val assTagRegex = Regex("\\{[^}]+\\}")
    private val multiSpaceRegex = Regex("\\s+")
    private val duplicateWordRegex = Regex("(?<![\\u0980-\\u09FF\\w])([\\u0980-\\u09FF\\w]+)(\\s+\\1(?![\\u0980-\\u09FF\\w]))+", RegexOption.IGNORE_CASE)
    private val trailingPunctRegex = Regex("[.!?…‽¡¿]+$")
    private val leadingPunctRegex = Regex("^[¡¿\"'“”‘’\\-–—\\s]+")

    // Helper: creates a Bengali-aware word-boundary regex so substring rules NEVER corrupt longer verbs
    // (e.g. "কি বলছ" will NEVER corrupt "কি বলছেন" into "কী বলছোন"!).
    private fun bnWordRegex(phrase: String): Regex =
        Regex("(?<![\\u0980-\\u09FF])${Regex.escape(phrase)}(?![\\u0980-\\u09FF])")

    // Detects explicit religious reference to "Allah" in the original source subtitle
    private val explicitAllahSourceRegex = Regex("\\ballah\\b", RegexOption.IGNORE_CASE)

    // Detects anime / mythology / fantasy deity phrasing in English source subtitles
    private val fantasyDeitySourceRegex = Regex(
        "\\b(" +
            "(?:a|the|some|any|another|one|true|false|fake|real|evil|dark|ancient|old|new|fallen|outer|almighty|living|mere|" +
            "sun|moon|sea|sky|storm|thunder|lightning|war|death|fire|flame|wind|earth|forest|mountain|demon|dragon|sword|" +
            "shinigami|guardian|creator|destroyer|underworld|water|ice|light|shadow)\\s+god" +
            "|gods|goddess|goddesses|godhood|godlike|demigod|deity|deities|kami|face\\s+of\\s+(?:a\\s+)?god" +
            "|power\\s+of\\s+(?:a\\s+)?god|like\\s+a\\s+god|become\\s+a\\s+god|is\\s+a\\s+god|was\\s+a\\s+god" +
            "|be\\s+a\\s+god|god\\s+of\\s+[a-z]+" +
            ")\\b",
        RegexOption.IGNORE_CASE
    )

    // Detects yes/no English questions where Bengali should use "কি" rather than "কী"
    private val englishYesNoQuestionRegex = Regex(
        "^(?:are|is|am|do|does|did|was|were|can|could|will|would|shall|should|have|has|had|don't|doesn't|didn't|aren't|isn't|won't|can't)\\b",
        RegexOption.IGNORE_CASE
    )

    /**
     * Exact smart cinema Bangla mappings for common standalone movie/anime/drama lines
     * where neural translators often produce stiff or comical literal Bangla.
     */
    private val directCinemaBanglaMap: Map<String, String> = mapOf(
        "what the hell" to "এসব কী হচ্ছে?!",
        "what the heck" to "আরে, এসব কী হচ্ছে?!",
        "what on earth" to "এসব কী কাণ্ড?!",
        "what is going on" to "এখানে কী হচ্ছে?",
        "what's going on" to "কী চলছে এখানে?",
        "what happened" to "কী হয়েছে?",
        "what's happening" to "কী হচ্ছেটা কী?",
        "what is this" to "এটা কী?!",
        "what's this" to "এটা আবার কী?",
        "who are you" to "তুমি কে?",
        "who the hell are you" to "আরে, তুমি কে?!",
        "no way" to "এ হতেই পারে না!",
        "no chance" to "কোনো সুযোগই নেই!",
        "impossible" to "অসম্ভব!",
        "are you kidding me" to "তুমি কি মজা করছো নাকি?!",
        "you're kidding" to "তুমি নিশ্চয়ই মজা করছো!",
        "you must be kidding" to "তুমি নিশ্চয়ই ঠাট্টা করছো!",
        "just kidding" to "আরে, মজা করছিলাম!",
        "seriously" to "সত্যিই?!",
        "for real" to "সত্যি বলছো?!",
        "hold on" to "একটু দাঁড়াও!",
        "hang on" to "একটু থামো!",
        "wait a minute" to "এক মিনিট দাঁড়াও!",
        "wait a second" to "একটু দাঁড়াও তো!",
        "just a second" to "একটু দাঁড়াও।",
        "just a minute" to "এক মিনিট।",
        "wait for me" to "আমার জন্য দাঁড়াও!",
        "shut up" to "চুপ কর!",
        "be quiet" to "চুপ থাকো!",
        "stop it" to "থামো তো!",
        "that's enough" to "অনেক হয়েছে, থামো!",
        "enough already" to "যথেষ্ট হয়েছে!",
        "come on" to "আরে, চলো না!",
        "let's go" to "চলো যাই!",
        "here we go" to "এই তো শুরু হলো!",
        "hurry up" to "তাড়াতাড়ি করো!",
        "watch out" to "সাবধান!",
        "look out" to "সাবধান, দেখে!",
        "be careful" to "সাবধানে থেকো!",
        "calm down" to "শান্ত হও!",
        "take it easy" to "আরে, এত উত্তেজিত হোয়ো না!",
        "how dare you" to "তোমার কত বড় সাহস!",
        "damn it" to "ধ্যাত্তেরি!",
        "god damn it" to "আহ, সর্বনাশ!",
        "oh no" to "ওহ না, সর্বনাশ!",
        "oh my god" to "হায় রে, এ কী কাণ্ড!",
        "my god" to "হায় রে, এ কী!",
        "good god" to "এ কী কাণ্ড!",
        "thank goodness" to "যাক, বাঁচা গেল!",
        "thank god" to "যাক, বাঁচা গেল!",
        "good grief" to "উফ, কী ঝামেলা!",
        "what a pain" to "কী এক ঝামেলা!",
        "give me a break" to "আরে, ছাড়ো তো!",
        "leave it to me" to "এটা আমার ওপর ছেড়ে দাও।",
        "leave me alone" to "আমাকে একটু একা থাকতে দাও!",
        "never mind" to "বাদ দাও, কিছু না।",
        "forget it" to "বাদ দাও তো!",
        "don't worry" to "চিন্তা কোরো না।",
        "no worries" to "কোনো চিন্তা নেই।",
        "no problem" to "কোনো ব্যাপার না।",
        "it's fine" to "ঠিক আছে, সমস্যা নেই।",
        "i'm fine" to "আমি ঠিক আছি।",
        "are you okay" to "তুমি ঠিক আছো তো?",
        "are you alright" to "তুমি ঠিক আছো তো?",
        "i got it" to "বুঝে গেছি!",
        "got it" to "বুঝেছি!",
        "i see" to "ওহ, বুঝলাম।",
        "makes sense" to "হ্যাঁ, কথাটা যুক্তিসঙ্গত।",
        "of course" to "অবশ্যই!",
        "naturally" to "স্বাভাবিক!",
        "as expected" to "যেমনটা ভেবেছিলাম!",
        "trust me" to "আমার ওপর ভরসা রাখো।",
        "believe me" to "বিশ্বাস করো আমাকে।",
        "my bad" to "আমারই ভুল হয়েছে।",
        "i'm sorry" to "আমি দুঃখিত।",
        "excuse me" to "একটু শুনুন।",
        "thank you" to "ধন্যবাদ!",
        "thanks a lot" to "অনেক ধন্যবাদ!",
        "you're welcome" to "স্বাগতম!",
        "don't mess with me" to "আমার সাথে পাঙ্গা নিয়ো না!",
        "get out of here" to "এখান থেকে যাও তো!",
        "get lost" to "ভাগো এখান থেকে!",
        "long time no see" to "অনেক দিন পর দেখা!",
        "what do you mean" to "তুমি কী বলতে চাইছো?",
        "i don't care" to "আমার তাতে কিছু যায় আসে না।",
        "who cares" to "কার কী আসে যায়!",
        "no idea" to "কোনো ধারণা নেই।",
        "not bad" to "মন্দ না!",
        "too bad" to "খুব খারাপ হলো!",
        "take care" to "নিজের খেয়াল রেখো।",
        "good luck" to "শুভকামনা!",
        "over here" to "এই দিকে!",
        "run" to "পালাও!",
        "run away" to "জলদি পালাও!",
        "you bastard" to "শয়তান কোথাকার!",
        "how could this happen" to "এটা কীভাবে সম্ভব হলো?!",
        "are you serious" to "তুমি কি সত্যি বলছো?!",
        "you have got to be kidding me" to "তুমি নিশ্চয়ই মজা করছো!",
        "you've got to be kidding me" to "তুমি নিশ্চয়ই মজা করছো!",
        "what are you talking about" to "তুমি এসব কী বলছো?!",
        "what are you saying" to "তুমি কী বলছো?!",
        "cómo te atreves" to "তোমার কত বড় সাহস!"
    )

    // Pre-translation English normalizations so on-device neural models produce smart, accurate cinema Bangla
    private val englishPreTranslationNormalizations: List<Pair<Regex, String>> = listOf(
        // 1. Anime / fantasy / mythology deity disambiguation (prevents "a god" -> "একটা আল্লাহ")
        Regex("\\bfor god'?s sake\\b", RegexOption.IGNORE_CASE) to "please",
        Regex("\\boh my god\\b", RegexOption.IGNORE_CASE) to "oh my goodness",
        Regex("\\bgood god\\b", RegexOption.IGNORE_CASE) to "oh my goodness",
        Regex("\\bmy god\\b", RegexOption.IGNORE_CASE) to "oh my goodness",
        Regex("\\bswear to god\\b", RegexOption.IGNORE_CASE) to "swear honestly",
        Regex("\\bthank god\\b", RegexOption.IGNORE_CASE) to "thank goodness",
        Regex(
            "\\b(a|the|some|any|another|one|true|false|fake|real|evil|dark|ancient|old|new|fallen|outer|almighty|living|mere|" +
                "sun|moon|sea|sky|storm|thunder|lightning|war|death|fire|flame|wind|earth|forest|mountain|demon|dragon|sword|" +
                "shinigami|guardian|creator|destroyer|underworld|water|ice|light|shadow)\\s+god\\b",
            RegexOption.IGNORE_CASE
        ) to "$1 deity",
        Regex("\\bface of a god\\b", RegexOption.IGNORE_CASE) to "face of a deity",
        Regex("\\bface of god\\b", RegexOption.IGNORE_CASE) to "face of a deity",
        Regex("\\bpower of a god\\b", RegexOption.IGNORE_CASE) to "power of a deity",
        Regex("\\bpower of god\\b", RegexOption.IGNORE_CASE) to "power of a deity",
        Regex("\\blike a god\\b", RegexOption.IGNORE_CASE) to "like a deity",
        Regex("\\bbecome a god\\b", RegexOption.IGNORE_CASE) to "become a deity",
        Regex("\\bgod of\\b", RegexOption.IGNORE_CASE) to "deity of",
        Regex("\\bgods\\b", RegexOption.IGNORE_CASE) to "deities",
        Regex("\\bgodhood\\b", RegexOption.IGNORE_CASE) to "divinity",
        Regex("\\bgodlike\\b", RegexOption.IGNORE_CASE) to "divine",
        Regex("\\bdemigod\\b", RegexOption.IGNORE_CASE) to "half-deity",

        // 2. Casual English slang & idioms that neural models translate too literally
        Regex("\\bgonna\\b", RegexOption.IGNORE_CASE) to "going to",
        Regex("\\bwanna\\b", RegexOption.IGNORE_CASE) to "want to",
        Regex("\\bgotta\\b", RegexOption.IGNORE_CASE) to "have to",
        Regex("\\bain't\\b", RegexOption.IGNORE_CASE) to "is not",
        Regex("\\bdunno\\b", RegexOption.IGNORE_CASE) to "do not know",
        Regex("\\blemme\\b", RegexOption.IGNORE_CASE) to "let me",
        Regex("\\bgimme\\b", RegexOption.IGNORE_CASE) to "give me",
        Regex("\\bkinda\\b", RegexOption.IGNORE_CASE) to "kind of",
        Regex("\\bsorta\\b", RegexOption.IGNORE_CASE) to "sort of",
        Regex("\\bc'mon\\b", RegexOption.IGNORE_CASE) to "come on",
        Regex("\\by'all\\b", RegexOption.IGNORE_CASE) to "you all",
        Regex("\\b'cause\\b", RegexOption.IGNORE_CASE) to "because",
        Regex("\\bcuz\\b", RegexOption.IGNORE_CASE) to "because",
        Regex("\\bgotcha\\b", RegexOption.IGNORE_CASE) to "got you",
        Regex("\\bwhatcha\\b", RegexOption.IGNORE_CASE) to "what are you",
        Regex("\\bdamn it\\b", RegexOption.IGNORE_CASE) to "oh no",
        Regex("\\bwhat the hell\\b", RegexOption.IGNORE_CASE) to "what on earth",
        Regex("\\bwhat the heck\\b", RegexOption.IGNORE_CASE) to "what on earth",
        Regex("\\bwho the hell\\b", RegexOption.IGNORE_CASE) to "who on earth",
        Regex("\\bwhere the hell\\b", RegexOption.IGNORE_CASE) to "where on earth",
        Regex("\\bwhy the hell\\b", RegexOption.IGNORE_CASE) to "why on earth",
        Regex("\\bhow the hell\\b", RegexOption.IGNORE_CASE) to "how on earth",
        Regex("\\bare you kidding me\\b", RegexOption.IGNORE_CASE) to "are you joking",
        Regex("\\bkidding me\\b", RegexOption.IGNORE_CASE) to "joking with me",
        Regex("\\bgive me a break\\b", RegexOption.IGNORE_CASE) to "stop bothering me",
        Regex("\\bdon't mess with\\b", RegexOption.IGNORE_CASE) to "do not fight with",
        Regex("\\bcut it out\\b", RegexOption.IGNORE_CASE) to "stop it",
        Regex("\\bknock it off\\b", RegexOption.IGNORE_CASE) to "stop doing that",
        Regex("\\bhang in there\\b", RegexOption.IGNORE_CASE) to "stay strong",
        Regex("\\bhold on\\b", RegexOption.IGNORE_CASE) to "wait a moment",
        Regex("\\bhang on\\b", RegexOption.IGNORE_CASE) to "wait a moment",
        Regex("\\bwatch out\\b", RegexOption.IGNORE_CASE) to "be careful",
        Regex("\\blook out\\b", RegexOption.IGNORE_CASE) to "be careful",
        Regex("\\bfigure out\\b", RegexOption.IGNORE_CASE) to "understand",
        Regex("\\bpass out\\b", RegexOption.IGNORE_CASE) to "faint",
        Regex("\\bfreak out\\b", RegexOption.IGNORE_CASE) to "panic",
        Regex("\\bscrew up\\b", RegexOption.IGNORE_CASE) to "make a mistake",
        Regex("\\bmess up\\b", RegexOption.IGNORE_CASE) to "make a mistake",
        Regex("\\bright away\\b", RegexOption.IGNORE_CASE) to "immediately",
        Regex("\\bno way\\b", RegexOption.IGNORE_CASE) to "that is impossible",
        Regex("\\bfor real\\b", RegexOption.IGNORE_CASE) to "really"
    )

    // Strict word-boundary Bengali polish rules (NEVER corrupts longer conjugated words!)
    private val banglaWordBoundaryReplacements: List<Pair<Regex, String>> = listOf(
        // 1. Repair any mangled ML Kit verb typos (e.g., "বলছোন" -> "বলছেন")
        bnWordRegex("বলছোন") to "বলছেন",
        bnWordRegex("করছোন") to "করছেন",
        bnWordRegex("যাচ্ছোন") to "যাচ্ছেন",
        bnWordRegex("আসছোন") to "আসছেন",
        bnWordRegex("দেখছোন") to "দেখছেন",
        bnWordRegex("খাচ্ছোন") to "খাচ্ছেন",
        bnWordRegex("হচ্ছোন") to "হচ্ছেন",
        bnWordRegex("নিচ্ছোন") to "নিচ্ছেন",
        bnWordRegex("দিচ্ছোন") to "দিচ্ছেন",
        bnWordRegex("থাকছোন") to "থাকছেন",
        bnWordRegex("ভাবছোন") to "ভাবছেন",
        bnWordRegex("চাইছোন") to "চাইছেন",
        bnWordRegex("পারছোন") to "পারছেন",
        bnWordRegex("জানছোন") to "জানছেন",
        bnWordRegex("শুনছোন") to "শুনছেন",

        // 2. Sadhu -> Chalit verb & pronoun polish (word-boundary safe)
        bnWordRegex("করিতেছি") to "করছি",
        bnWordRegex("করিতেছ") to "করছো",
        bnWordRegex("করিতেছে") to "করছে",
        bnWordRegex("করিতেছেন") to "করছেন",
        bnWordRegex("করিতে") to "করতে",
        bnWordRegex("করিয়াছি") to "করেছি",
        bnWordRegex("করিয়াছে") to "করেছে",
        bnWordRegex("করিয়াছেন") to "করেছেন",
        bnWordRegex("করিয়া") to "করে",
        bnWordRegex("যাইতেছি") to "যাচ্ছি",
        bnWordRegex("যাইতেছ") to "যাচ্ছো",
        bnWordRegex("যাইতেছে") to "যাচ্ছে",
        bnWordRegex("যাইতেছেন") to "যাচ্ছেন",
        bnWordRegex("যাইতে") to "যেতে",
        bnWordRegex("যাইয়া") to "গিয়ে",
        bnWordRegex("হইতেছি") to "হচ্ছি",
        bnWordRegex("হইতেছে") to "হচ্ছে",
        bnWordRegex("হইতে") to "হতে",
        bnWordRegex("হইয়াছে") to "হয়েছে",
        bnWordRegex("হইয়া") to "হয়ে",
        bnWordRegex("বলিতেছি") to "বলছি",
        bnWordRegex("বলিতেছ") to "বলছো",
        bnWordRegex("বলিতেছে") to "বলছে",
        bnWordRegex("বলিতেছেন") to "বলছেন",
        bnWordRegex("বলিতে") to "বলতে",
        bnWordRegex("বলিয়া") to "বলে",
        bnWordRegex("দেখিতেছি") to "দেখছি",
        bnWordRegex("দেখিতেছ") to "দেখছো",
        bnWordRegex("দেখিতেছে") to "দেখছে",
        bnWordRegex("দেখিতেছেন") to "দেখছেন",
        bnWordRegex("দেখিতে") to "দেখতে",
        bnWordRegex("দেখিয়া") to "দেখে",
        bnWordRegex("আসিতেছি") to "আসছি",
        bnWordRegex("আসিতেছে") to "আসছে",
        bnWordRegex("আসিতেছেন") to "আসছেন",
        bnWordRegex("আসিতে") to "আসতে",
        bnWordRegex("আসিয়া") to "এসে",
        bnWordRegex("খাইতেছি") to "খাচ্ছি",
        bnWordRegex("খাইতেছে") to "খাচ্ছে",
        bnWordRegex("খাইতে") to "খেতে",
        bnWordRegex("থাকিতে") to "থাকতে",
        bnWordRegex("থাকিয়া") to "থেকে",
        bnWordRegex("লইয়া") to "নিয়ে",
        bnWordRegex("দিয়া") to "দিয়ে",
        bnWordRegex("তাহার") to "তার",
        bnWordRegex("তাহাকে") to "তাকে",
        bnWordRegex("তাহারা") to "তারা",
        bnWordRegex("তাহাদের") to "তাদের",
        bnWordRegex("তাহা") to "তা",
        bnWordRegex("ইহা") to "এটা",
        bnWordRegex("ইহার") to "এটার",
        bnWordRegex("উহা") to "ওটা",
        bnWordRegex("উহার") to "ওটার",
        bnWordRegex("কাহাকে") to "কাকে",
        bnWordRegex("কাহার") to "কার",
        bnWordRegex("কেননা") to "কারণ",

        // 3. Unconditional mistranslation safeguard: "একটা/একটি আল্লাহ" is ALWAYS anime/fantasy "a god" -> দেবতা
        bnWordRegex("একটা আল্লাহর") to "কোনো দেবতার",
        bnWordRegex("একটি আল্লাহর") to "কোনো দেবতার",
        bnWordRegex("একজন আল্লাহর") to "কোনো দেবতার",
        bnWordRegex("কোনো আল্লাহর") to "কোনো দেবতার",
        bnWordRegex("কোন আল্লাহর") to "কোনো দেবতার",
        bnWordRegex("একটা আল্লাহকে") to "কোনো দেবতাকে",
        bnWordRegex("একটি আল্লাহকে") to "কোনো দেবতাকে",
        bnWordRegex("একটা আল্লাহ") to "একজন দেবতা",
        bnWordRegex("একটি আল্লাহ") to "একজন দেবতা",
        bnWordRegex("একজন আল্লাহ") to "একজন দেবতা",
        bnWordRegex("কোনো আল্লাহ") to "কোনো দেবতা",
        bnWordRegex("কোন আল্লাহ") to "কোনো দেবতা",
        bnWordRegex("আল্লাহদের") to "দেবতাদের",
        bnWordRegex("আল্লাহগণ") to "দেবতারা",

        // 4. Robotic ML Kit cinema/dialogue patterns -> smart spoken Bangla
        bnWordRegex("তুমি কিভাবে সাহস") to "তোমার কত বড় সাহস",
        bnWordRegex("আপনি কিভাবে সাহস") to "তোমার কত বড় সাহস",
        bnWordRegex("কীভাবে সাহস") to "কত বড় সাহস",
        bnWordRegex("কিভাবে সাহস") to "কত বড় সাহস",
        bnWordRegex("আপনি কি নিশ্চিত") to "তুমি কি নিশ্চিত",
        bnWordRegex("আপনি কি ঠিক আছেন") to "তুমি ঠিক আছো তো",
        bnWordRegex("আপনি কি বলতে চাচ্ছেন") to "তুমি কী বলতে চাইছো",
        bnWordRegex("আপনি কী বলতে চাচ্ছেন") to "তুমি কী বলতে চাইছো",
        bnWordRegex("আপনি কি বলছেন যে") to "তুমি কি বলছো যে",
        bnWordRegex("আপনি কী বলছেন যে") to "তুমি কি বলছো যে",
        bnWordRegex("চিন্তা করবেন না") to "চিন্তা কোরো না",
        bnWordRegex("ভয় পাবেন না") to "ভয় পেয়ো না",
        bnWordRegex("ভয় পেও না") to "ভয় পেয়ো না",
        bnWordRegex("তাড়াতাড়ি করুন") to "তাড়াতাড়ি করো",
        bnWordRegex("অপেক্ষা করুন") to "একটু দাঁড়াও",
        bnWordRegex("আমার কথা শুনুন") to "আমার কথা শোনো",
        bnWordRegex("আমাকে বিশ্বাস করুন") to "আমাকে বিশ্বাস করো",
        bnWordRegex("সতর্ক থাকুন") to "সাবধানে থেকো",
        bnWordRegex("দয়া করে থামুন") to "থামো তো",
        bnWordRegex("অনুগ্রহ করে") to "দয়া করে",
        bnWordRegex("আমি দুঃখিত যে") to "দুঃখিত,",
        bnWordRegex("আপনাকে অনেক ধন্যবাদ") to "অনেক ধন্যবাদ",
        bnWordRegex("আপনাকে ধন্যবাদ") to "ধন্যবাদ",
        bnWordRegex("আমি বুঝতে পেরেছি") to "বুঝে গেছি",
        bnWordRegex("বুঝতে পেরেছি") to "বুঝেছি",
        bnWordRegex("কোনো উপায় নেই") to "এ হতেই পারে না",
        bnWordRegex("কোন উপায় নেই") to "এ হতেই পারে না",
        bnWordRegex("কি নরক") to "এসব কী হচ্ছে",
        bnWordRegex("কী নরক") to "এসব কী হচ্ছে",
        bnWordRegex("কি হচ্ছে") to "কী হচ্ছে",
        bnWordRegex("কি হয়েছে") to "কী হয়েছে",
        bnWordRegex("কি হলো") to "কী হলো",
        bnWordRegex("কি ব্যাপার") to "কী ব্যাপার",
        bnWordRegex("কি করছ") to "কী করছো",
        bnWordRegex("কি বলছ") to "কী বলছো",
        bnWordRegex("কিভাবে") to "কীভাবে",
        bnWordRegex("কোন সমস্যা") to "কোনো সমস্যা",
        bnWordRegex("কোন কিছু") to "কোনো কিছু",
        bnWordRegex("কারন") to "কারণ",
        bnWordRegex("সধারন") to "সাধারণ",
        bnWordRegex("ধারনা") to "ধারণা",
        bnWordRegex("হয়ে ছিল") to "হয়েছিল",
        bnWordRegex("করে ছিল") to "করেছিল",
        bnWordRegex("বলে ছিল") to "বলেছিল",
        bnWordRegex("গিয়ে ছিল") to "গিয়েছিল",
        bnWordRegex("দিয়ে ছিল") to "দিয়েছিল",
        bnWordRegex("নিয়ে ছিল") to "নিয়েছিল",
        bnWordRegex("এটি একটি") to "এটা একটা",
        bnWordRegex("সেটি একটি") to "ওটা একটা",
        bnWordRegex("একটি খুব") to "খুব",
        bnWordRegex("এটি") to "এটা",
        bnWordRegex("সেটি") to "ওটা",

        // 5. Proper human/person/deity classifiers (never "একটা দেবতা" or "একটা মানুষ")
        bnWordRegex("একটি দেবতার") to "কোনো দেবতার",
        bnWordRegex("একটা দেবতার") to "কোনো দেবতার",
        bnWordRegex("একটি দেবতাকে") to "একজন দেবতাকে",
        bnWordRegex("একটা দেবতাকে") to "একজন দেবতাকে",
        bnWordRegex("একটি দেবতা") to "একজন দেবতা",
        bnWordRegex("একটা দেবতা") to "একজন দেবতা",
        bnWordRegex("একটি দেবীর") to "কোনো দেবীর",
        bnWordRegex("একটা দেবীর") to "কোনো দেবীর",
        bnWordRegex("একটি দেবী") to "একজন দেবী",
        bnWordRegex("একটা দেবী") to "একজন দেবী",
        bnWordRegex("একটি মানুষ") to "একজন মানুষ",
        bnWordRegex("একটা মানুষ") to "একজন মানুষ",
        bnWordRegex("একটি লোক") to "একজন লোক",
        bnWordRegex("একটা লোক") to "একজন লোক",
        bnWordRegex("একটি বন্ধু") to "একজন বন্ধু",
        bnWordRegex("একটা বন্ধু") to "একজন বন্ধু",
        bnWordRegex("একটি শত্রু") to "একজন শত্রু",
        bnWordRegex("একটা শত্রু") to "একজন শত্রু",
        bnWordRegex("একটি রাজা") to "একজন রাজা",
        bnWordRegex("একটা রাজা") to "একজন রাজা",
        bnWordRegex("একটি রানী") to "একজন রানী",
        bnWordRegex("একটা রানী") to "একজন রানী",
        bnWordRegex("একটি যোদ্ধা") to "একজন যোদ্ধা",
        bnWordRegex("একটা যোদ্ধা") to "একজন যোদ্ধা",
        bnWordRegex("একটি জলদস্যু") to "একজন জলদস্যু",
        bnWordRegex("একটা জলদস্যু") to "একজন জলদস্যু",
        bnWordRegex("একটি দানব") to "একজন দানব",
        bnWordRegex("একটা দানব") to "একজন দানব",
        bnWordRegex("একটি শয়তান") to "একজন শয়তান",
        bnWordRegex("একটা শয়তান") to "একজন শয়তান",
        bnWordRegex("একটি") to "একটা"
    )

    // Context-aware deity replacements applied ONLY when source has fantasy/mythology "god"/"deity" and NOT "Allah"
    private val contextAwareDeityReplacements: List<Pair<Regex, String>> = listOf(
        bnWordRegex("আল্লাহর") to "দেবতার",
        bnWordRegex("আল্লাহকে") to "দেবতাকে",
        bnWordRegex("আল্লাহ") to "দেবতা",
        bnWordRegex("ঈশ্বরের") to "দেবতার",
        bnWordRegex("ঈশ্বরকে") to "দেবতাকে",
        bnWordRegex("ঈশ্বর") to "দেবতা",
        bnWordRegex("সৃষ্টিকর্তার") to "দেবতার",
        bnWordRegex("সৃষ্টিকর্তা") to "দেবতা"
    )

    // Yes/No question "কী" -> "কি" corrections (e.g. "Are you saying...?" -> "আপনি কি বলছেন...?")
    private val yesNoKiReplacements: List<Pair<Regex, String>> = listOf(
        bnWordRegex("আপনি কী বলছেন") to "আপনি কি বলছেন",
        bnWordRegex("তুমি কী বলছো") to "তুমি কি বলছো",
        bnWordRegex("তুমি কী বলছ") to "তুমি কি বলছো",
        bnWordRegex("আপনি কী ভাবছেন") to "আপনি কি ভাবছেন",
        bnWordRegex("তুমি কী ভাবছো") to "তুমি কি ভাবছো",
        bnWordRegex("আপনি কী জানেন") to "আপনি কি জানেন",
        bnWordRegex("তুমি কী জানো") to "তুমি কি জানো",
        bnWordRegex("আপনি কী মনে করেন") to "আপনি কি মনে করেন",
        bnWordRegex("তুমি কী মনে করো") to "তুমি কি মনে করো",
        bnWordRegex("এটা কী") to "এটা কি",
        bnWordRegex("ওটা কী") to "ওটা কি"
    )

    /**
     * Checks if a short cinema/anime cue matches a high-confidence natural spoken Bangla phrase.
     * Returns null for longer or general sentences so ML Kit translates them dynamically.
     */
    fun tryDirectSmartBangla(rawSource: String): String? {
        val cleaned = rawSource
            .replace(htmlTagRegex, "")
            .replace(assTagRegex, "")
            .replace("♪", "")
            .replace("♫", "")
            .replace(multiSpaceRegex, " ")
            .trim()
        if (cleaned.isEmpty() || cleaned.length > 42) return null

        val normalizedKey = cleaned
            .replace(leadingPunctRegex, "")
            .replace(trailingPunctRegex, "")
            .replace("’", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()

        directCinemaBanglaMap[normalizedKey]?.let { return it }

        // Handle dramatic Spanish/English "How dare you, ...!" style patterns cleanly
        if (normalizedKey.startsWith("how dare you")) {
            return "তোমার কত বড় সাহস!"
        }
        return null
    }

    fun prepareSourceForTranslation(raw: String): String {
        var text = raw
            .replace("\\N", " ")
            .replace("\\n", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(htmlTagRegex, "")
            .replace(assTagRegex, "")
            .replace("♪", "")
            .replace("♫", "")
            .replace('\n', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()

        // Strip decorative leading speaker dashes only when single-speaker line
        if (text.startsWith("- ") && text.indexOf(" - ") < 0) {
            text = text.removePrefix("- ").trim()
        }

        val preservesAllah = explicitAllahSourceRegex.containsMatchIn(text)
        for ((pattern, replacement) in englishPreTranslationNormalizations) {
            if (preservesAllah && replacement.contains("deit", ignoreCase = true)) continue
            text = pattern.replace(text, replacement)
        }
        return text.trim()
    }

    fun polishTranslatedSubtitle(
        translated: String,
        targetLanguage: AiSubtitleLanguage,
        originalSource: String? = null
    ): String {
        // Preserve explicit multi-speaker line breaks ("- ...\n- ...")
        if (translated.contains('\n')) {
            val sourceLines = originalSource?.split('\n')
            val lines = translated.split('\n').mapIndexedNotNull { idx, line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) null
                else polishSingleLine(trimmed, targetLanguage, sourceLines?.getOrNull(idx) ?: originalSource)
            }
            if (lines.isNotEmpty()) return lines.joinToString("\n")
        }
        return wrapForCinemaReadability(polishSingleLine(translated, targetLanguage, originalSource))
    }

    private fun polishSingleLine(
        translated: String,
        targetLanguage: AiSubtitleLanguage,
        originalSource: String?
    ): String {
        var text = translated
            .replace(htmlTagRegex, "")
            .replace(assTagRegex, "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(multiSpaceRegex, " ")
            .trim()

        if (text.isEmpty()) return ""

        if (targetLanguage == AiSubtitleLanguage.BENGALI) {
            // 1. Apply strict word-boundary replacements (zero substring verb corruption)
            for ((regex, natural) in banglaWordBoundaryReplacements) {
                text = regex.replace(text, natural)
            }

            // 2. Context-aware fantasy/anime deity correction ("a god" / "sun god" / "gods" -> দেবতা, NEVER আল্লাহ)
            if (!originalSource.isNullOrBlank() &&
                !explicitAllahSourceRegex.containsMatchIn(originalSource) &&
                fantasyDeitySourceRegex.containsMatchIn(originalSource)
            ) {
                for ((regex, replacement) in contextAwareDeityReplacements) {
                    text = regex.replace(text, replacement)
                }
                // Re-apply classifier polish if "একটা দেবতার" / "একটা দেবতা" emerged
                text = bnWordRegex("একটা দেবতার").replace(text, "কোনো দেবতার")
                text = bnWordRegex("একটি দেবতার").replace(text, "কোনো দেবতার")
                text = bnWordRegex("একটা দেবতা").replace(text, "একজন দেবতা")
                text = bnWordRegex("একটি দেবতা").replace(text, "একজন দেবতা")
            }

            // 3. Smart yes/no question "কি" vs open-question "কী"
            val cleanedSrc = originalSource?.trim()?.replace(leadingPunctRegex, "")?.trim().orEmpty()
            val isYesNoQuestion = cleanedSrc.isNotEmpty() && englishYesNoQuestionRegex.containsMatchIn(cleanedSrc)
            val looksLikeEmbeddedClauseYesNo =
                text.contains("বলছেন এটা") || text.contains("বলছো এটা") ||
                    text.contains("বলছেন ওটা") || text.contains("বলছো ওটা") ||
                    text.contains("বলছেন যে") || text.contains("বলছো যে")
            if (isYesNoQuestion || looksLikeEmbeddedClauseYesNo) {
                for ((regex, replacement) in yesNoKiReplacements) {
                    text = regex.replace(text, replacement)
                }
            } else {
                // Open "What is this/that?" stays "কী"
                text = text
                    .replace("এটা কি?", "এটা কী?")
                    .replace("ওটা কি?", "ওটা কী?")
                    .replace("এটা কি?!", "এটা কী?!")
                    .replace("ওটা কি?!", "ওটা কী?!")
            }

            // 4. Fix awkward punctuation spacing & mixed dari/question artifacts
            text = text
                .replace(" ।", "।")
                .replace(" ?", "?")
                .replace(" !", "!")
                .replace(" ,", ",")
                .replace(" .", "।")
                .replace("?!।", "?!")
                .replace("!?।", "!?")
                .replace("?।", "?")
                .replace("!।", "!")
                .replace("।?", "?")
                .replace("।!", "!")
                .replace("...", "…")
                .replace(Regex("।{2,}"), "।")
                .replace(Regex("\\s+"), " ")
                .trim()

            // Convert trailing ASCII period to proper Bengali dari (।) if line contains Bengali script
            if (text.endsWith(".") && !text.endsWith("..") && text.any { it in '\u0980'..'\u09FF' }) {
                text = text.dropLast(1) + "।"
            }
        } else {
            text = text
                .replace(" ?", "?")
                .replace(" !", "!")
                .replace(" ,", ",")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        // Remove accidental duplicate consecutive words
        text = duplicateWordRegex.replace(text, "$1").trim()
        return text
    }

    /**
     * Wraps longer lines (> 44 chars) into two balanced lines so mobile subtitles are super easy to read.
     */
    private fun wrapForCinemaReadability(text: String): String {
        if (text.length <= 44 || text.contains('\n')) return text
        val mid = text.length / 2
        var bestBreak = -1
        var bestDist = Int.MAX_VALUE
        for (i in text.indices) {
            if (text[i] == ' ') {
                val dist = kotlin.math.abs(i - mid)
                if (dist < bestDist && i >= 12 && (text.length - i) >= 10) {
                    bestDist = dist
                    bestBreak = i
                }
            }
        }
        return if (bestBreak > 0) {
            text.substring(0, bestBreak).trim() + "\n" + text.substring(bestBreak + 1).trim()
        } else {
            text
        }
    }
}
