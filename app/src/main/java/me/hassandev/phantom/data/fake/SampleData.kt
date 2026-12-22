package me.hassandev.phantom.data.fake

import me.hassandev.phantom.data.model.SheetTab

/** A made-up content calendar for previews, tests and debug builds. Nothing here is real. */
object SampleData {
    /** Its decision changes "on the PC" just before the first idea edit is sent, so deciding on it shows a conflict. */
    const val CONFLICT_IDEA = "Sample conflict: this row changes on the PC while you look at it"

    fun grids(): Map<SheetTab, List<List<String>>> = mapOf(
        SheetTab.YouTube to listOf(
            listOf("Project", "Title", "Status", "URL", "Publish Date", "Platform", "Next step"),
            listOf("tiny-robot", "I Built a Tiny Robot That Waters My Plants", "New", "", "", "YouTube", "Write the script"),
            listOf("paper-planes", "Paper Planes, but Engineered", "Scripted", "", "", "YouTube", "Make the thumbnail"),
            listOf("desk-reset", "My 10 Minute Desk Reset", "Recorded", "", "", "YouTube", "Review the cut"),
            listOf("night-train", "24 Hours on the Slowest Night Train", "Ready to Schedule", "", "", "YouTube", "Pick a publish date"),
            listOf("bread-lab", "The Bread Lab: 7 Loaves, 1 Winner", "Scheduled", "https://youtu.be/sampleVid01", "December 28, 2026", "YouTube", ""),
            listOf("keyboard-garden", "Growing Moss in a Keyboard", "Uploaded", "https://www.youtube.com/watch?v=jNQXAC9IVRw", "December 14, 2026", "YouTube", "Pick clips for Shorts"),
            listOf("old-camera", "Shooting a Week on a 1970s Camera", "Needs Repackaging", "https://youtu.be/sampleVid03", "November 30, 2026", "YouTube", "Try a new thumbnail"),
            listOf("map-room", "Drawing a Map From Memory", "Waiting for music", "", "", "YouTube", ""),
            listOf("first-video", "Hello, This Is My First Video", "Archived", "https://youtu.be/sampleVid04", "January 5, 2026", "YouTube", ""),
        ),
        SheetTab.Ideas to listOf(
            listOf("Idea", "Source", "Source Type", "Confidence Score", "Best Formats", "Decision", "Reason"),
            listOf("A beginner's guide to repairing a wooden chair", "Could you show how you fixed that wobbly chair? - https://example.com/comments/1", "YouTube comment", "92", "Long video, Short", "", ""),
            listOf("Why cheap notebooks are better for sketching", "I never dare to draw in my expensive one - https://example.com/comments/2", "YouTube comment", "88", "Short, Written post", "", ""),
            listOf(CONFLICT_IDEA, "Made up for testing - https://example.com/comments/3", "YouTube comment", "85", "Short", "", ""),
            listOf("Testing five ways to keep herbs alive indoors", "My basil dies every single winter - https://example.com/comments/4", "YouTube comment", "81", "Long video", "", ""),
            listOf("One pan breakfast for people who hate mornings", "https://example.com/threads/5", "Forum thread", "77", "Short", "", ""),
            listOf("What I'd pack for a week with one small bag", "Packing list please! - https://example.com/comments/6", "YouTube comment", "74", "Long video, Newsletter", "", ""),
            listOf("How to read a paper map without getting lost", "Nobody teaches this any more - https://example.com/comments/7", "YouTube comment", "69", "Long video, Short, Written post", "", ""),
            listOf("A calm explanation of sourdough starters", "Every guide makes it sound like chemistry class - https://example.com/comments/8", "YouTube comment", "64", "Written post", "Maybe", "After the bread video"),
            listOf("Turning a broken lamp into a planter", "", "Own idea", "", "Short", "Yes", ""),
            listOf("Ranking every pen in my drawer", "https://example.com/threads/9", "Forum thread", "41", "Short", "No", "Done to death"),
        ),
        SheetTab.IdeasArchive to listOf(
            listOf("Idea", "Source", "Source Type", "Confidence Score", "Best Formats", "Decision", "Reason", "Reviewed"),
            listOf("Building a bird feeder from scrap wood", "More woodwork! - https://example.com/comments/10", "YouTube comment", "90", "Long video", "Yes", "", "December 10, 2026"),
            listOf("A tour of my bookshelf", "https://example.com/threads/11", "Forum thread", "52", "Long video", "No", "Too personal", "December 3, 2026"),
            listOf("Knots everyone should know", "The bowline part was great - https://example.com/comments/12", "YouTube comment", "79", "Short", "Maybe", "", "November 21, 2026"),
        ),
        SheetTab.Written to listOf(
            listOf("Post", "Platform", "Status", "URL", "Media"),
            listOf("**I waited six years to fix a chair.**\n\nIt took twenty minutes.\n\n- Glue\n- Two clamps\n- One podcast\n\nWhat are you putting off?", "LinkedIn", "Draft", "", ""),
            listOf("# The slow train is the point\n\nNobody takes a 24 hour train to *arrive*.\n\nI wrote about it [here](https://example.com/train).", "Substack", "Draft", "", "train.jpg"),
            listOf("Moss grows in keyboards. Ask me how I know.", "Twitter", "Reviewed", "", ""),
            listOf("Seven loaves, one winner, zero regrets.", "Threads", "Posted", "https://example.com/posts/4", "loaf.jpg"),
        ),
        SheetTab.Shorts to listOf(
            listOf(
                "Project", "Clip ID", "Rank", "Score", "Verdict", "Duration (s)", "Decision", "Status", "Title", "Hook line", "Hook", "Alone", "Payoff",
                "Pull", "Idea", "Reason", "Transcript", "Source times", "B-roll", "Short path", "Long video URL", "Posted URLs", "Publish date", "Notes", "Drive file ID",
            ),
            clip("keyboard-garden", "c01", "1", "8.7", "keep", "41.5", "", "Candidate", "Moss Eats Keyboards", "This keyboard is alive."),
            clip("keyboard-garden", "c02", "2", "8.1", "keep", "33", "", "Candidate", "The Spray Bottle Trick", "I water my keyboard twice a day."),
            clip("keyboard-garden", "c03", "3", "6.9", "maybe", "52", "", "Candidate", "", "Every key is a tiny field."),
            clip("keyboard-garden", "c04", "4", "4.2", "drop", "58", "", "Candidate", "", "So the first thing I did was read a manual."),
            clip("old-camera", "c01", "1", "9.0", "keep", "38", "Selected", "Rendered", "One Roll, One Week", "I had 36 photos for seven days.", drive = "sample-drive-file-1"),
            clip("old-camera", "c02", "2", "8.4", "keep", "29", "Selected", "Rendered", "The Light Meter Lied", "Every photo from Monday is black."),
            clip("old-camera", "c05", "3", "7.7", "maybe", "45", "Selected", "Approved", "Strangers Say Yes", "I asked ten strangers for a portrait.", drive = "sample-drive-file-3"),
            clip("old-camera", "c07", "4", "6.0", "maybe", "47", "", "Candidate", "", "The shop owner laughed at me."),
            clip("old-camera", "c08", "", "5.1", "replaced", "44", "", "Candidate", "", "An older plan's clip."),
            clip("bread-lab", "c02", "1", "8.8", "keep", "36", "Selected", "Scheduled", "The Loaf That Exploded", "Do not open the oven.", publish = "2026-12-29 18:30"),
            clip("bread-lab", "c03", "2", "8.0", "keep", "31", "Selected", "Posted", "Flour Is Not Just Flour", "These two bags look the same.", publish = "2026-12-20 18:30", posted = "https://youtube.com/shorts/sampleVid09"),
            clip("bread-lab", "c06", "3", "7.1", "maybe", "49", "Discarded", "Candidate", "", "Let me weigh the salt again."),
        ),
    )

    private fun clip(
        project: String, id: String, rank: String, score: String, verdict: String, duration: String, decision: String, status: String,
        title: String, hook: String, publish: String = "", posted: String = "", drive: String = "",
    ) = listOf(
        project, id, rank, score, verdict, duration, decision, status, title, hook, "8", "7", "9", "8", "A small moment that stands on its own.",
        "Opens on a surprise and pays it off.", "$hook And that is where it gets interesting, because nobody warned me about the next part.",
        "03:10-03:52", "", "", "https://youtu.be/sampleVid01", posted, publish, "", drive,
    )
}
