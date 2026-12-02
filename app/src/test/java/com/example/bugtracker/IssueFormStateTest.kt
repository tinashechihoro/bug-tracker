package com.example.bugtracker

import androidx.lifecycle.SavedStateHandle
import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.local.Priority
import com.example.bugtracker.ui.IssueFormViewModel
import com.example.bugtracker.ui.SubmitState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IssueFormStateTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun viewModel(dao: FakeDao) =
        IssueFormViewModel(IssueRepository(dao, FlakyApi(failures = 0)) { }, SavedStateHandle())

    /**
     * Regression test for the v1.2 hotfix.
     *
     * The view model is activity-scoped, so it survives leaving the form. If it stays parked
     * on SavedLocally, the screen closes itself the moment it is opened again and the user
     * can only ever file one ticket per app launch.
     */
    @Test
    fun `the saved signal is consumed so the form can be opened again`() = runTest {
        val dao = FakeDao()
        val vm = viewModel(dao)

        vm.onTitle("Login crashes on double tap")
        vm.submit()
        advanceUntilIdle()

        assertEquals(SubmitState.SavedLocally, vm.state.value)
        assertEquals(1, dao.all().size)

        vm.onSavedHandled()
        assertEquals(SubmitState.Editing, vm.state.value)   // ready for the next ticket
    }

    /**
     * Regression test for the v1.2 hotfix.
     *
     * SavedStateHandle.remove() leaves a StateFlow handed out earlier sitting on its last
     * value, so the form reopened holding the previous ticket and saved it a second time.
     */
    @Test
    fun `a saved draft is cleared so the next ticket does not start pre-filled`() = runTest {
        val dao = FakeDao()
        val vm = viewModel(dao)

        vm.onTitle("Login crashes on double tap")
        vm.onDescription("Tapping Sign in twice quickly closes the app")
        vm.onPriority(Priority.CRITICAL)
        vm.submit()
        advanceUntilIdle()

        assertEquals(1, dao.all().size)
        assertEquals("", vm.title.value)
        assertEquals("", vm.description.value)
        assertEquals(Priority.MEDIUM.name, vm.priority.value)
    }

    @Test
    fun `a blank title is rejected before anything is written to the database`() = runTest {
        val dao = FakeDao()
        val vm = viewModel(dao)

        vm.onTitle("   ")
        vm.submit()
        advanceUntilIdle()

        assertTrue(vm.state.value is SubmitState.Error)
        assertTrue(dao.all().isEmpty())
    }
}
