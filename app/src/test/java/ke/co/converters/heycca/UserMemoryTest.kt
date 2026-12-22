package ke.co.converters.heycca

import ke.co.converters.heycca.data.memory.UserMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserMemoryTest {
    @Test fun survivesSavingAndAvoidsDuplicates() {
        val memory = UserMemory("Peter").withSong("Sura Yako").withSong("sura yako").withNote("I teach")
        assertEquals(1, memory.songs.size)
        assertEquals(memory, UserMemory.decode(memory.encode()))
        assertTrue("Your name is Peter." in memory.describe())
    }

    @Test fun emptyOrBrokenDataIsEmptyMemory() {
        assertTrue(UserMemory.decode(null).isEmpty)
        assertTrue(UserMemory.decode("broken").isEmpty)
    }
}
