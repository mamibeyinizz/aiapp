package com.example

import com.example.utils.Roles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RolesTest {
    @Test
    fun onlyExactRulesRolesAreRecognized() {
        assertEquals("admin", Roles.normalize("admin"))
        assertEquals("mudur", Roles.normalize("mudur"))
        assertEquals("garson", Roles.normalize("garson"))
        // firestore.rules bunları tanımaz -> uygulama da tanımamalı
        listOf("Admin", " admin", "yonetici", "yönetici", "administrator", "patron",
            "müdür", "manager", "waiter", "Garson", "", null).forEach {
            assertEquals("'$it' tanınmamalı", "", Roles.normalize(it))
        }
    }

    @Test
    fun managementAnnouncementClassification() {
        assertTrue(Roles.isManagementAnnouncement("admin", "branch", "b1"))
        assertTrue(Roles.isManagementAnnouncement("mudur", "all_staff", "all"))
        assertFalse(Roles.isManagementAnnouncement("mudur", "branch", "b1"))
        assertFalse(Roles.isManagementAnnouncement("mudur", "all", "all"))
        assertTrue(Roles.isManagementAnnouncement("", "branch", "all"))
    }

    @Test
    fun newRolesAreRecognizedExactly() {
        listOf("mutfak", "bar", "komi").forEach { assertEquals(it, Roles.normalize(it)) }
        listOf("Mutfak", "BAR", " komi", "mutfak ").forEach { assertEquals("", Roles.normalize(it)) }
        assertEquals(setOf("admin", "mudur", "garson", "mutfak", "bar", "komi"), Roles.ALL)
    }

    @Test
    fun turkishLabels() {
        assertEquals("Mutfak", Roles.label("mutfak"))
        assertEquals("Bar", Roles.label("bar"))
        assertEquals("Komi", Roles.label("komi"))
        assertEquals("Garson", Roles.label("garson"))
        assertEquals("Müdür", Roles.label("mudur"))
        assertEquals("Personel", Roles.label("???"))
        assertEquals("Mutfak Hesabı", Roles.accountLabel("mutfak"))
    }

    @Test
    fun shiftRolesIncludeNewRolesButNotManagement() {
        listOf("garson", "mutfak", "bar", "komi").forEach { assertTrue(Roles.isShiftRole(it)) }
        listOf("admin", "mudur", "", null).forEach { assertFalse(Roles.isShiftRole(it)) }
    }

    @Test
    fun managerNeverSeesAdminOrMudurInPicker() {
        listOf(true, false).forEach { flag ->
            val managerRoles = Roles.creatableRoles("mudur", flag)
            assertFalse(managerRoles.contains("admin"))
            assertFalse(managerRoles.contains("mudur"))
        }
        assertEquals(listOf("garson", "mutfak", "bar", "komi"), Roles.creatableRoles("mudur", true))
        assertEquals(listOf("mudur", "garson", "mutfak", "bar", "komi"), Roles.creatableRoles("admin", true))
        assertTrue(Roles.creatableRoles("garson", true).isEmpty())
        assertTrue(Roles.creatableRoles("mutfak", true).isEmpty())
    }

    @Test
    fun newRolesHiddenWhenCloudFlagOff() {
        assertEquals(listOf("garson"), Roles.creatableRoles("mudur", false))
        assertEquals(listOf("mudur", "garson"), Roles.creatableRoles("admin", false))
    }
}
