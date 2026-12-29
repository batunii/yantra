import XCTest

/// The GitHub screen, removing a workspace, and giving a task to somebody — the flows behind review
/// fable-ios-rest B-01, M-04 and M-06. None of these talk to GitHub: a signed-in screen comes from
/// `-uitest-connect` with a made-up token, and the second workspace from `-uitest-shared`.
final class SignInAndWorkspaceUITests: YantraUITestCase {

    /// B-01: a workspace with a task that never reached its repository says so before it is removed,
    /// and its one destructive button says what it loses.
    func testRemovingAWorkspaceWithUnsyncedWorkSaysWhatWouldBeLost() {
        launch(route: "workspace:fixture-shared", extra: ["-uitest-shared"])

        let remove = app.buttons["Remove from this device"]
        XCTAssertTrue(remove.waitForExistence(timeout: 10), "the workspace screen did not come up")
        remove.tap()

        let warning = app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "only on this phone")).firstMatch
        XCTAssertTrue(warning.waitForExistence(timeout: 4), "removing said nothing about work that exists only here")
        let anyway = app.buttons.containing(NSPredicate(format: "label BEGINSWITH %@", "Remove anyway and lose")).firstMatch
        XCTAssertTrue(anyway.exists, "the destructive button does not say what it loses")
        // Not signed in, so there is no sync to offer — and nothing pretends there is.
        XCTAssertFalse(app.buttons["Sync, then remove"].exists)
        // The plain "Remove Team from this device" is not offered while work would be lost.
        XCTAssertFalse(app.buttons["Remove Team from this device"].exists)

        app.buttons["Keep it"].tap()
        XCTAssertTrue(remove.waitForExistence(timeout: 4), "Keep it did not put the screen back")
    }

    /// B-01, signed in: the safe way is offered first.
    func testRemovingWhileSignedInOffersToSyncFirst() {
        launch(route: "workspace:fixture-shared",
               extra: ["-uitest-shared", "-uitest-connect", "tester/tasks", "not-a-real-token", "tester"])
        let remove = app.buttons["Remove from this device"]
        XCTAssertTrue(remove.waitForExistence(timeout: 10))
        remove.tap()
        XCTAssertTrue(app.buttons["Sync, then remove"].waitForExistence(timeout: 4), "no way to keep the unsynced work")
    }

    /// M-04: signing out and revoking are both asked about, and revoking says it only opens GitHub.
    func testSignOutAndRevokeAreConfirmed() {
        launch(route: "github", extra: ["-uitest-connect", "tester/tasks", "not-a-real-token", "tester"])

        let signOut = app.buttons["Sign out"]
        XCTAssertTrue(signOut.waitForExistence(timeout: 10), "the signed-in screen did not come up")
        signOut.tap()
        let ask = app.alerts["Sign out of GitHub?"]
        XCTAssertTrue(ask.waitForExistence(timeout: 4), "signing out was not confirmed")
        ask.buttons["Cancel"].tap()
        XCTAssertTrue(app.staticTexts["tester"].waitForExistence(timeout: 4), "Cancel signed out anyway")

        let revoke = app.buttons.containing(NSPredicate(format: "label CONTAINS %@", "Revoke access on GitHub")).firstMatch
        XCTAssertTrue(revoke.exists)
        revoke.tap()
        let revoking = app.alerts["Revoke Yantra on GitHub?"]
        XCTAssertTrue(revoking.waitForExistence(timeout: 4), "revoking was not confirmed")
        XCTAssertTrue(revoking.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "until you press Revoke")).firstMatch.exists,
                      "the confirmation does not say GitHub keeps the permission until it is removed there")
        revoking.buttons["Cancel"].tap()
        XCTAssertTrue(app.staticTexts["tester"].waitForExistence(timeout: 4))
    }

    /// M-06: a typed name that is not a GitHub login is refused, with the reason, and nothing is
    /// written to the task.
    func testALoginWithASpaceIsRefused() {
        launch(route: "open:\(Fixture.plainTaskId)")

        let give = el("task.assign")
        XCTAssertTrue(give.waitForExistence(timeout: 8))
        give.tap()
        let field = app.textFields["octocat"]
        XCTAssertTrue(field.waitForExistence(timeout: 6), "the assignee sheet did not open")
        field.tap()
        field.typeText("john smith")
        app.buttons["Give"].tap()

        let why = app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "letters, numbers and hyphens")).firstMatch
        XCTAssertTrue(why.waitForExistence(timeout: 4), "the refusal was not explained")
        XCTAssertTrue(field.exists, "the sheet closed as if the task had been given")
    }
}
