package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.auth.AuthSession
import com.example.di.AppContainer
import com.example.ui.navigation.BuildLedgerApp
import com.example.ui.navigation.Routes
import com.example.ui.theme.BuildLedgerTheme
import com.example.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end Compose UI regression tests verifying that every top-level navigation tab
 * (Home, Projects, Expenses, Calculators, Reports) remains clickable after any sequence
 * of tab transitions and secondary-screen visits.
 *
 * Specifically guards against the Kotlin Compose local-function-reference (`::navigateTopLevel`)
 * stale-capture bug where the initial tab stayed frozen in `FunctionReferenceImpl.equals()`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TabNavigationRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun launchApp() {
        val container = AppContainer(composeRule.activity.applicationContext)
        val testSession = AuthSession(
            uid = "qa_tab_nav_user",
            fullName = "QA Builder",
            email = "qa.tabs@buildledger.test"
        )
        composeRule.setContent {
            BuildLedgerTheme(themeMode = ThemeMode.LIGHT) {
                BuildLedgerApp(
                    container = container,
                    session = testSession,
                    themeMode = ThemeMode.LIGHT,
                    onCycleThemeMode = {},
                    onSelectThemeMode = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun clickTabAndAssertSelected(route: String) {
        composeRule.onNodeWithTag("nav_$route").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_$route").assertIsSelected()
    }

    @Test
    fun homeToProjectsAndBackToHomeRemainsClickable() {
        launchApp()

        // Starts on Home
        composeRule.onNodeWithTag("nav_${Routes.DASHBOARD}").assertIsSelected()

        // Go Home -> Projects
        clickTabAndAssertSelected(Routes.PROJECTS)

        // Go Projects -> Home (previously broken because ::navigateTopLevel captured "dashboard")
        clickTabAndAssertSelected(Routes.DASHBOARD)

        // Repeat Home -> Projects -> Home to confirm repeatability
        clickTabAndAssertSelected(Routes.PROJECTS)
        clickTabAndAssertSelected(Routes.DASHBOARD)
    }

    @Test
    fun allFiveBottomTabsRemainClickableAcrossEveryTransitionAndAfterSubScreen() {
        launchApp()

        // Round-trip from Home to every single other tab and back to Home
        clickTabAndAssertSelected(Routes.PROJECTS)
        clickTabAndAssertSelected(Routes.DASHBOARD)

        clickTabAndAssertSelected(Routes.EXPENSES)
        clickTabAndAssertSelected(Routes.DASHBOARD)

        clickTabAndAssertSelected(Routes.CALCULATORS)
        clickTabAndAssertSelected(Routes.DASHBOARD)

        clickTabAndAssertSelected(Routes.REPORTS)
        clickTabAndAssertSelected(Routes.DASHBOARD)

        // Full sequential sweep across all 5 tabs in multiple orders
        clickTabAndAssertSelected(Routes.PROJECTS)
        clickTabAndAssertSelected(Routes.EXPENSES)
        clickTabAndAssertSelected(Routes.CALCULATORS)
        clickTabAndAssertSelected(Routes.REPORTS)
        clickTabAndAssertSelected(Routes.PROJECTS)
        clickTabAndAssertSelected(Routes.EXPENSES)
        clickTabAndAssertSelected(Routes.REPORTS)
        clickTabAndAssertSelected(Routes.DASHBOARD)

        // Navigate to Projects -> open Project Form (bottom bar leaves composition) -> press Back
        // (bottom bar re-enters composition while on Projects) -> switch to Reports -> switch back
        // to Projects (previously stuck when bottom bar re-entered on Projects!) -> switch to Home
        clickTabAndAssertSelected(Routes.PROJECTS)
        composeRule.onNodeWithTag("projects_fab_create").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_${Routes.PROJECTS}").assertIsSelected()

        clickTabAndAssertSelected(Routes.REPORTS)
        clickTabAndAssertSelected(Routes.PROJECTS)
        clickTabAndAssertSelected(Routes.EXPENSES)
        clickTabAndAssertSelected(Routes.CALCULATORS)
        clickTabAndAssertSelected(Routes.DASHBOARD)
    }
}
