package me.hassandev.phantom.ui.projects

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ProjectStage
import me.hassandev.phantom.data.sheet.parseDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectGroupsTest {
    private val sample = runBlocking { FakePhantomRepository().projects.first() }
    private fun project(name: String, status: String, date: String = "") = Project(name.hashCode().toLong(), name, "", status, "", date, parseDate(date), "YouTube")

    @Test fun whatNeedsWorkComesFirstAndNothingIsLost() {
        val all = (ProjectStage.entries.map { it.label } + "Waiting for music" + "").map { project("p-$it", it) }
        assertEquals(
            listOf("Needs Repackaging", "Repurpose", "Ready to Schedule", "Reviewed", "Recorded", "Added Thumbnail", "Scripted", "New", "Waiting for music", "No stage", "Scheduled", "Uploaded"),
            groupProjects(all, ProjectFilter.Active).map { it.label },
        )
        assertEquals(listOf("Archived"), groupProjects(all, ProjectFilter.Archived).map { it.label })
        assertEquals(all.size, groupProjects(all, ProjectFilter.InProgress).size + groupProjects(all, ProjectFilter.Published).size + 1)
    }

    @Test fun scheduledSoonestFirstAndUploadedNewestFirst() {
        fun names(status: String) = groupProjects(
            listOf(project("none", status), project("late", status, "December 30, 2026"), project("early", status, "December 2, 2026")), ProjectFilter.Active,
        ).single().projects.map { it.project }
        assertEquals(listOf("early", "late", "none"), names("Scheduled"))
        assertEquals(listOf("late", "early", "none"), names("uploaded"))
        assertEquals(listOf("none", "late", "early"), names("New"))
    }

    @Test fun searchMatchesEveryWordAnywhere() {
        fun found(query: String, filter: ProjectFilter = ProjectFilter.Active) = groupProjects(sample, filter, query).flatMap { it.projects }.map { it.project }
        assertEquals(listOf("keyboard-garden"), found(" MOSS  keyboard-garden "))
        assertEquals(listOf("old-camera", "paper-planes"), found("thumbnail"))
        assertEquals(emptyList<String>(), found("first video"))
        assertEquals(listOf("first-video"), found("first video", ProjectFilter.Archived))
    }

    @Test fun steps() {
        assertEquals(1, ProjectStage.New.step)
        assertEquals(7, ProjectStage.Scheduled.step)
        assertEquals(PIPELINE_STEPS, ProjectStage.Uploaded.step)
        assertEquals(PIPELINE_STEPS, ProjectStage.Repurpose.step)
        assertNull(ProjectStage.Archived.step)
        assertNull((null as ProjectStage?).step)
    }

    @Test fun shortsByStatusWithoutReplacedOnes() = runBlocking<Unit> {
        val clips = FakePhantomRepository().clips.first()
        fun counts(project: String) = shortsOf(sample.first { it.project == project }, clips).mapValues { it.value.size }.toList()
        assertEquals(listOf("Rendered" to 2, "Approved" to 1, "Candidate" to 1), counts("old-camera"))
        assertEquals(listOf("Scheduled" to 1, "Posted" to 1, "Discarded" to 1), counts("bread-lab"))
        assertEquals(emptyList<Any>(), counts("map-room"))
    }
}
