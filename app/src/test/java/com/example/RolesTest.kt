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
}
