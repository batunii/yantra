import SwiftUI
import UniformTypeIdentifiers
import YantraCore

/// GitHub: the device flow, the install trip, and connecting a repository — `SignInScreen`.
struct SignInView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var phase
    @Binding var path: NavigationPath

    enum Stage: Equatable { case idle, starting, waiting(GitHubAuth.DeviceCode), failed(String) }
    @State private var stage: Stage = .idle
    @State private var login: String? = SyncSettings.login
    @State private var repoText = SyncSettings.repo?.slug ?? ""
    @State private var newName = "yantra-tasks"
    @State private var note: (String, Bool)? = nil
    @State private var busy = false
    @State private var copied = false
    /// Set when polling has missed GitHub more than once, so the screen can say it is still trying
    /// rather than claiming to be waiting on the person.
    @State private var struggling: String?
    /// GitHub's approval page while it is up, presented over the app.
    @State private var approving: URL?
    /// Which bargain is being struck. Remembered once signed in, because everything the token can
    /// and cannot do follows from it.
    @State private var method: GitHubAuth.Method = SyncSettings.method
    /// Join something that exists, or start something that does not. Two genuinely different
    /// operations, so two modes rather than one field trying to tell them apart.
    @State private var joining = true
    /// The repositories this sign-in can actually see. Empty until they arrive, and empty is a
    /// perfectly ordinary answer — a fresh account has none.
    @State private var mine: [GitHubTransport.Listed] = []
    @State private var loadingRepos = false
    @State private var search = ""
    /// The repository already has tasks and this device has its own. Only the person can say which
    /// reading is true, so the screen asks rather than merging behind their back.
    @State private var forkInTheRoad: RepoRef?
    /// What went wrong the last time the fork was answered, said inside the question so the
    /// question can stay up and be answered again.
    @State private var forkError: String?
    /// The one poll for the code on screen. Held so leaving the screen or starting again stops it:
    /// a loop left running could finish minutes later and overwrite the sign-in made since.
    @State private var polling: Task<Void, Never>?
    /// The repository list could not be had at all — a different sentence from "none came back".
    @State private var reposFailed = false
    /// A public repository about to be linked, waiting for the person to say they mean it.
    @State private var publicAsk: RepoRef?
    @State private var confirmSignOut = false
    @State private var confirmRevoke = false
    /// The other way in is open: a token made on GitHub.
    @State private var pasting = false
    /// What is in the secure field. Gone once it is stored, and when the screen is left.
    @State private var token = ""
    @State private var checking = false
    @State private var pasteFailed: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack { NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }; Spacer() }
                Text("GitHub").font(Face.display(32)).tracking(-0.6).foregroundStyle(y.ink).padding(.top, 18).padding(.bottom, 8)
                if let login { signedIn(login) } else { signedOut }
                Spacer().frame(height: 40)
            }.padding(.horizontal, Layout.pageMargin).padding(.top, 8).readableColumn()
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .sheet(item: $approving) { url in
            // Nothing is read from the sheet closing: the poll already running is the authority on
            // whether the approval landed, and it notices by itself.
            WebSignIn(url: url) { approving = nil }.ignoresSafeArea()
        }
        .task { await recoverOrphanToken(); await loadRepos() }
        .onChange(of: login) { _, _ in Task { await loadRepos() } }
        // Coming back from GitHub — "Choose repositories on GitHub", or making one there — is the
        // moment the list may have changed, and this screen is the one that has to notice.
        .onChange(of: phase) { _, p in if p == .active { Task { await loadRepos(force: true) } } }
        .onDisappear { polling?.cancel(); polling = nil; token = ""; checking = false }
        // The fork, asked where it cannot be missed. It used to be drawn at the bottom of a long
        // scroll, so on a small phone a tap on a repository near the top seemed to do nothing.
        .alert(forkInTheRoad.map { "\($0.slug) already has tasks" } ?? "",
               isPresented: Binding(get: { forkInTheRoad != nil }, set: { if !$0 { forkInTheRoad = nil } }),
               presenting: forkInTheRoad) { ref in
            Button(localTasks == 0 ? "Use the repository" : "Replace \(localTasks) task\(localTasks == 1 ? "" : "s") here",
                   role: localTasks == 0 ? nil : .destructive) { Task { await adopt(ref) } }
            Button("Keep both") { Task { await keepBoth(ref) } }
            // Nothing was recorded while the question was up, so there is nothing to take back.
            Button("Not now", role: .cancel) { forkError = nil }
        } message: { ref in
            Text(forkMessage(ref))
        }
        .alert(publicAsk.map { "\($0.slug) is public" } ?? "",
               isPresented: Binding(get: { publicAsk != nil }, set: { if !$0 { publicAsk = nil } }),
               presenting: publicAsk) { ref in
            Button("Use it anyway", role: .destructive) { Task { await connect(ref, publicOK: true) } }
            Button("Cancel", role: .cancel) {}
        } message: { ref in
            Text(PublicRepo.warning(ref.slug))
        }
        .alert("Sign out of GitHub?", isPresented: $confirmSignOut) {
            Button("Sign out", role: .destructive) { deleteAccountCredential() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(signOutWords)
        }
        .alert(SyncSettings.isPasted ? "Delete this token on GitHub?" : "Revoke Yantra on GitHub?", isPresented: $confirmRevoke) {
            Button("Sign out and open GitHub", role: .destructive) {
                let page = SyncSettings.isPasted ? PastedToken.manageURL : GitHubAuth.revokeURL(SyncSettings.method)
                deleteAccountCredential()
                openURL(page)
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(SyncSettings.isPasted
                 ? "This signs you out on this phone, then opens GitHub. The token goes on working, wherever else it is used, until you delete it on that page."
                 : "This signs you out on this phone, then opens GitHub. Yantra keeps its permission on your account — for every device — until you press Revoke on that page.")
        }
    }

    /// A token with no login beside it — what earlier builds left when `/user` failed straight after
    /// the poll. This screen hides Sign out without a login, so it could never be deleted. Asked
    /// once: GitHub naming its owner puts Sign out back; GitHub refusing it deletes it; no answer
    /// changes nothing.
    private func recoverOrphanToken() async {
        let outcome: OrphanToken.Outcome = await OrphanToken.settle(token: { Keychain.accountToken }, signedIn: { login != nil || SyncSettings.login != nil })
        switch outcome {
        case .leave: break
        case let .belongs(who):
            SyncSettings.login = who
            login = who
        case .remove: Keychain.accountToken = nil
        }
    }

    private static let notKept = "The Keychain on this phone did not take the token. Nothing was changed — try again."

    /// Tasks in this device's own workspace — what "Use the repository" would replace.
    private var localTasks: Int {
        model.index.nodes.values.filter { $0.workspaceId.isEmpty && $0.type == NodeType.task }.count
    }

    private func forkMessage(_ ref: RepoRef) -> String {
        let body = localTasks == 0
            ? "That repository already holds a Yantra list. There is nothing on this phone yet, so taking it costs nothing."
            : "That repository already holds a Yantra list of its own. Using it replaces the \(localTasks) task\(localTasks == 1 ? "" : "s") on this phone — keep both instead and \(ref.slug) is added as a separate workspace."
        return forkError.map { "Could not join: \($0)\n\n\(body)" } ?? body
    }

    private var signOutWords: String {
        let synced = model.allStores.filter { SyncSettings.repo(for: $0.id) != nil }.count
        switch synced {
        case 0: return "Deletes the token from this phone. Nothing on this phone is syncing through it."
        case 1: return "Deletes the token from this phone. One workspace syncs through this sign-in and will stop until you sign in again. Its files stay here."
        default: return "Deletes the token from this phone. \(synced) workspaces sync through this sign-in and will stop until you sign in again. Their files stay here."
        }
    }

    // MARK: signed out

    @ViewBuilder private var signedOut: some View {
        Text("Sync your tasks across devices, and share a list with people who can add to it.").font(Face.text(14.5)).foregroundStyle(y.secondary)
        switch stage {
        case .idle, .failed, .starting:
            // Two registrations, two bargains, and the difference is worth a screen rather than a
            // footnote: it decides how many devices you may use, whether Yantra can see a repository
            // without you installing it there, and whether a new repository can be made from inside
            // the app at all. Both are the device flow underneath.
            SectionLabel(text: "How much Yantra may see").padding(.top, 6)
            ForEach(GitHubAuth.offered(), id: \.self) { m in
                Button { method = m } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 8) {
                            YantraIcon(mark: method == m ? .check : .ring, size: YantraIcons.small,
                                       tint: method == m ? y.accent : y.dim)
                            Text(m.title).font(Face.text(14.5, .semibold)).foregroundStyle(y.ink)
                        }
                        Text(m.summary).font(Face.text(12)).foregroundStyle(y.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(14).frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: Layout.cardRadius)
                        .fill(method == m ? y.accentFill.opacity(0.5) : y.cardBg))
                    .overlay(RoundedRectangle(cornerRadius: Layout.cardRadius)
                        .stroke(method == m ? y.accentBorder : y.tileBorder, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("signin.method.\(m.rawValue)")
            }
            YantraButton(label: "Sign in with GitHub", tone: .soft, enabled: stage != .starting) { start() }
            // What the grant really is, for the method chosen. It used to promise "nothing that can
            // … change who can see it" for both, and `repo` carries admin on your own repositories —
            // the People panel adds collaborators with exactly that grant.
            Text(method == .full
                 ? "Asks GitHub for the repo permission: read and write to every repository you own, code included, and adding people to them. Yantra only writes its own yantra-tasks branch and adds people only when you ask, but the permission itself is that wide. You approve it on GitHub."
                 : "Yantra can read and write files only in the repositories you install it on, and cannot add people to them. You approve it on GitHub.")
                .font(Face.text(12)).foregroundStyle(y.dim)
            if case let .failed(why) = stage { Note(text: why, bad: true) }
            pasteToken.padding(.top, 12)
        case let .waiting(code):
            SectionLabel(text: "Your code").padding(.top, 8)
            Button { copy(code) } label: {
                HStack {
                    Text(code.userCode).font(Face.mono(30, bold: true)).kerning(4).foregroundStyle(y.ink)
                        .lineLimit(1).minimumScaleFactor(0.5)
                        .speechSpellsOutCharacters()
                        .layoutPriority(1)
                    Spacer()
                    YantraIcon(mark: .copy, size: YantraIcons.medium, tint: y.secondary)
                    Text(copied ? "Copied" : "Tap to copy").font(Face.text(12)).foregroundStyle(y.muted)
                }.padding(16).background(RoundedRectangle(cornerRadius: 14).fill(y.cardBg))
            }.buttonStyle(.plain)
            // Copied on the way out, every time — the same button, as on Android.
            //
            // Copying used to be a separate tap on the code box that you had to know was there, so
            // the ordinary route — read the code, press Open GitHub — arrived at GitHub's page with
            // nothing on the clipboard. There is no way to tell that apart from a page that refuses
            // to paste, and it reads as the second one.
            //
            // GitHub cannot be made to fill the field in for us: `?user_code=` on the verification
            // URL is carried through their sign-in redirect but ignored on arrival. The web flow
            // that would avoid the code entirely needs a client secret even with PKCE, and a secret
            // shipped inside an app is not a secret. So the code stays, and the most that can be
            // done is to make sure it is always there to paste.
            YantraButton(label: "Copy and continue", tone: .soft) {
                // GitHub's page in the system's own web-authentication sheet — see `WebSignIn`;
                // never a web view this app controls, since this is where a password is typed. And
                // only GitHub's page: anything else in the answer is refused rather than shown.
                guard let url = GitHubAuth.verificationURL(code) else {
                    cancelPolling()
                    stage = .failed("GitHub's answer pointed somewhere that is not github.com. Start again.")
                    return
                }
                copy(code)
                approving = url
            }
            Text("The code is copied when the page opens, so it is there to paste. GitHub asks for it once and then remembers this phone.")
                .font(Face.text(12)).foregroundStyle(y.dim)
            Text(struggling == nil
                 ? "Come back here once you have approved it — this screen picks it up as soon as you do."
                 : "Having trouble reaching GitHub — still trying. Your code is still good.")
                .font(Face.text(12.5)).foregroundStyle(struggling == nil ? y.muted : y.warning)
            // A way out that is not leaving the screen: the wrong method, a code typed nowhere.
            YantraButton(label: "Start over", tone: .quiet) {
                cancelPolling()
                approving = nil
                stage = .idle
            }.padding(.top, 6)
        }
    }

    /// Android's words and order. The field is a secure one, and what is in it is never logged, shown
    /// or put in an address: it goes to GitHub in a header, and then to the Keychain.
    @ViewBuilder private var pasteToken: some View {
        if !pasting {
            Button("Use an access token instead") { pasting = true }
                .font(Face.text(13, .semibold)).foregroundStyle(y.accentText)
                .frame(minHeight: 44)
        } else {
            VStack(alignment: .leading, spacing: 10) {
                SectionLabel(text: "Access token")
                Text("A fine-grained token with Contents: read and write. More work than signing in, and it can be limited to a single repository.")
                    .font(Face.text(12)).foregroundStyle(y.muted).fixedSize(horizontal: false, vertical: true)
                SecureField("github_pat_…", text: $token).font(Face.mono(14)).foregroundStyle(y.ink)
                    .autocorrectionDisabled().textInputAutocapitalization(.never)
                    .submitLabel(.go).onSubmit { usePasted() }
                    .padding(14).background(RoundedRectangle(cornerRadius: 12).fill(y.surfaceHigh))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(y.tileBorder, lineWidth: 1))
                    .accessibilityLabel("Access token")
                    .accessibilityIdentifier("signin.token")
                YantraButton(label: checking ? "Checking…" : "Connect", tone: .soft, enabled: canPaste) { usePasted() }
                if let pasteFailed { Note(text: pasteFailed, bad: true) }
                Button("Make a token on GitHub") { openURL(PastedToken.makeURL) }
                    .font(Face.text(13, .semibold)).foregroundStyle(y.accentText)
                    .frame(minHeight: 44)
            }
        }
    }

    private var canPaste: Bool { !checking && !token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    /// Kept only once GitHub has said whose it is, like the sign-in above, and given up with the screen.
    private func usePasted() {
        guard canPaste else { return }
        cancelPolling()
        stage = .idle
        pasteFailed = nil
        checking = true
        let typed = token
        polling = Task {
            let outcome: PastedToken.Outcome = await PastedToken.check(typed)
            if Task.isCancelled { return }
            checking = false
            switch outcome {
            case .cancelled: break
            case let .failed(why): pasteFailed = why
            case let .signedIn(good, who):
                guard SyncSettings.signIn(good, login: who, with: nil) else { pasteFailed = Self.notKept; break }
                forgetTyped()
                login = who
            }
            polling = nil
        }
    }

    /// The field closes and what was typed in it goes: signed in, by either way, or signed out.
    private func forgetTyped() {
        token = ""
        pasting = false
        pasteFailed = nil
    }

    private func cancelPolling() {
        polling?.cancel()
        polling = nil
        struggling = nil
        checking = false
    }

    /// On this phone only, and gone when the code is: a sign-in code on Universal Clipboard would
    /// sit on every Mac and iPad on the account, and outlive its fifteen minutes there.
    private func copy(_ code: GitHubAuth.DeviceCode) {
        UIPasteboard.general.setItems(
            [[UTType.utf8PlainText.identifier: code.userCode]],
            options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(TimeInterval(code.expiresIn))])
        copied = true
    }

    /// Asks for a code and waits for it to be approved — one run at a time.
    ///
    /// Starting again cancels the run before, and so does leaving the screen. The token is stored
    /// only once GitHub has said whose it is (`DeviceSignIn`): stored first, a dropped connection
    /// between the poll and `/user` left a live token on the phone with no login beside it — and
    /// with no login this screen hides Sign out, so there was no way to delete it.
    private func start() {
        cancelPolling()
        copied = false
        stage = .starting
        let chosen = method
        polling = Task {
            let code: GitHubAuth.DeviceCode
            do { code = try await GitHubAuth.requestCode(chosen) }
            catch {
                if !Task.isCancelled { stage = .failed("Cannot reach GitHub — \(error.localizedDescription)") }
                return
            }
            if Task.isCancelled { return }
            // Deliberately **not** opened here. Throwing the browser up the instant the code
            // arrives puts GitHub's "enter the code" page in front of somebody who has not seen the
            // code yet and has nothing on their clipboard to paste. The button does both, in that
            // order, when they are ready.
            stage = .waiting(code)
            let outcome = await DeviceSignIn.run(
                code: code,
                poll: { await GitHubAuth.poll(code, chosen) },
                viewer: { token in
                    try await GitHubTransport(repo: RepoRef(owner: "x", name: "x"), token: token).viewer()?.login
                },
                struggling: { struggling = $0 ? "cannot reach GitHub" : nil })
            // A run that was stopped says nothing, whatever GitHub answered meanwhile.
            if Task.isCancelled { return }
            switch outcome {
            case .cancelled:
                return
            case let .failed(why):
                approving = nil
                stage = .failed(why)
            case let .signedIn(token, who):
                approving = nil
                guard SyncSettings.signIn(token, login: who, with: chosen) else { stage = .failed(Self.notKept); break }
                login = who
                stage = .idle
                forgetTyped()
            }
            polling = nil
        }
    }

    // MARK: signed in

    @ViewBuilder private func signedIn(_ login: String) -> some View {
        HStack(spacing: 12) {
            YantraIcon(mark: .check, size: YantraIcons.medium, tint: y.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text(login).font(Face.text(15, .bold)).foregroundStyle(y.ink)
                Text(SyncSettings.isPasted
                     ? "A token you pasted. The name on your commits, and who a task is assigned to"
                     : "The name on your commits, and who a task is assigned to").font(Face.text(12)).foregroundStyle(y.muted)
            }
        }.padding(16).background(RoundedRectangle(cornerRadius: 14).fill(y.cardBg))

        // A GitHub App authenticates perfectly and can see nothing at all until it is installed on
        // the repositories it may read. That state is the most confusing one to leave somebody in —
        // signed in, and every repository "not found" — so it is said here rather than discovered.
        if SyncSettings.method.needsInstall {
            Button { openURL(GitHubAuth.installURL()) } label: {
                linkRow("Choose repositories on GitHub",
                        "This sign-in sees only the ones you install Yantra on")
            }.buttonStyle(.plain)
        }

        if let repo = SyncSettings.repo { connected(repo) } else { notConnected(login) }

        if let (text, bad) = note { Note(text: text, bad: bad) }
        YantraButton(label: "Sign out", tone: .quiet) { confirmSignOut = true }.padding(.top, 10)
        Text("Signing out deletes the token from this device. Your workspaces keep their files, and stop syncing until you sign in again.")
            .font(Face.text(12)).foregroundStyle(y.dim)
        // Yantra has no account of its own to delete — GitHub holds the authorisation, and this is
        // where it is withdrawn. Reachable from inside the app rather than described in a sentence,
        // because "go and find it on the website" is not a way to revoke anything.
        YantraButton(label: SyncSettings.isPasted ? "Delete the token on GitHub" : "Revoke access on GitHub", tone: .quiet, mark: .openOut) { confirmRevoke = true }.padding(.top, 8)
        // Said as what it does: GitHub cannot be told from here (revoking needs a client secret no
        // app can hold), so this signs out here and opens the page where the person removes it.
        Text(SyncSettings.isPasted
             ? "Signs out here and opens GitHub, where you delete the token itself."
             : "Signs out here and opens GitHub, where you remove Yantra's permission for every device.")
            .font(Face.text(12)).foregroundStyle(y.dim)
    }

    // MARK: a repository is connected

    @ViewBuilder private func connected(_ repo: RepoRef) -> some View {
        SectionLabel(text: "Your tasks").padding(.top, 10)
        Text("Everything on this device is pushed to \(repo.slug)").font(Face.text(14)).foregroundStyle(y.secondary)
        YantraButton(label: busy ? "Syncing…" : "Sync now", tone: .soft, enabled: !busy) { Task { await syncNow() } }
        if let s = SyncSettings.lastStatus { Text(s).font(Face.text(12.5)).foregroundStyle(s.hasPrefix("Not") ? y.overdue : y.muted) }

        // Who can push here, and how to add somebody — in the app where the sign-in allows it, and
        // on GitHub where it does not. See `PeoplePanel`.
        SectionLabel(text: "People").padding(.top, 18)
        PeoplePanel(workspaceId: "")

        SectionLabel(text: "On GitHub").padding(.top, 18)
        Button { openURL(GitHubAuth.repoSettingsURL(repo.slug)) } label: {
            linkRow("Repository settings", "Rename it, or delete it — Yantra never does either")
        }.buttonStyle(.plain)

        YantraButton(label: "Disconnect repository", tone: .quiet) {
            SyncSettings.repo = nil
            note = ("Disconnected. Your tasks stay on this device, and stay in \(repo.slug).", false)
        }.padding(.top, 14)
        Text("Stops syncing. Nothing is deleted on either side.").font(Face.text(12)).foregroundStyle(y.dim)
    }

    private func linkRow(_ title: String, _ subtitle: String) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(Face.text(15, .semibold)).foregroundStyle(y.ink)
                Text(subtitle).font(Face.text(12)).foregroundStyle(y.muted)
            }
            Spacer()
            YantraIcon(mark: .openOut, size: YantraIcons.small, tint: y.dim)
        }
        .padding(14).background(RoundedRectangle(cornerRadius: Layout.cardRadius).fill(y.cardBg)).padding(.top, 8)
    }

    // MARK: nothing is connected yet

    @ViewBuilder private func notConnected(_ login: String) -> some View {
        SectionLabel(text: "Back up your tasks").padding(.top, 10)
        Text("Your tasks are only on this phone. A private repository gives them somewhere to live and a second device to appear on.")
            .font(Face.text(14)).foregroundStyle(y.secondary)

        HStack(spacing: 8) {
            SelectChip(label: "A repository you have", selected: joining, stretch: true) { joining = true; note = nil }
            SelectChip(label: "Make a new one", selected: !joining, stretch: true) { joining = false; note = nil }
        }.padding(.top, 6)

        if joining { join } else { make(login) }

        Text("Tasks are kept on a branch called yantra-tasks. Your code is never downloaded and never changed — the two never share a commit.")
            .font(Face.text(12)).foregroundStyle(y.dim).padding(.top, 4)

    }

    @ViewBuilder private var join: some View {
        // Typed from memory is how this gets pointed at a repository that is not there, and the
        // failure then arrives a screen later as a 404. The list is also the only honest answer for
        // an App installation given three repositories: a fourth cannot be reached however
        // correctly its name is spelled.
        SectionLabel(text: "Your repositories").padding(.top, 14)
        if loadingRepos {
            Text("Asking GitHub…").font(Face.text(12.5)).foregroundStyle(y.muted).padding(.vertical, 8)
        } else if reposFailed {
            Text("Could not get the list from GitHub. Refresh, or type one below.").font(Face.text(12.5)).foregroundStyle(y.warning).padding(.vertical, 8)
        } else if mine.isEmpty {
            Text(SyncSettings.method.needsInstall
                 ? "None yet — this sign-in sees only the repositories you install Yantra on. Choose some on GitHub, then refresh."
                 : "None came back. Type one below, or make a new one.")
                .font(Face.text(12.5)).foregroundStyle(y.muted).padding(.vertical, 8)
        } else {
            if mine.count > 6 {
                TextField("Search", text: $search).font(Face.text(14)).foregroundStyle(y.ink)
                    .autocorrectionDisabled().textInputAutocapitalization(.never)
                    .padding(12).background(RoundedRectangle(cornerRadius: 12).fill(y.surfaceHigh))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(y.tileBorder, lineWidth: 1))
                    .padding(.bottom, 6)
            }
            let shown = mine.filter { search.isEmpty || $0.slug.localizedCaseInsensitiveContains(search) }.prefix(12)
            ForEach(Array(shown)) { r in
                Button { repoText = r.slug; Task { await connect() } } label: {
                    HStack(spacing: 10) {
                        YantraIcon(mark: .list, size: YantraIcons.small, tint: y.secondary)
                        Text(r.slug).font(Face.mono(13)).foregroundStyle(r.canPush ? y.ink : y.dim).lineLimit(1)
                        Spacer(minLength: 6)
                        // Only the surprising half is said. Private is what a task list should be
                        // and what Yantra makes; public is the one worth noticing before you put
                        // your week into it.
                        if !r.isPrivate { Text("public").font(Face.text(11)).foregroundStyle(y.warning) }
                        // Said here rather than after a failed push: read access looks identical to
                        // write access until the first commit, a week later.
                        if !r.canPush { Text("read only").font(Face.text(11)).foregroundStyle(y.dim) }
                        if repoText == r.slug, busy { Text("…").font(Face.text(12)).foregroundStyle(y.muted) }
                    }
                    .padding(.horizontal, 14).padding(.vertical, 11)
                    .background(RoundedRectangle(cornerRadius: 12).fill(y.cardBg))
                }
                .buttonStyle(.plain).disabled(!r.canPush || busy).padding(.bottom, 6)
            }
        }
        Button(loadingRepos ? "Asking GitHub…" : "Refresh the list") { Task { await loadRepos(force: true) } }
            .font(Face.text(12.5, .bold)).foregroundStyle(y.accentText).disabled(loadingRepos)

        SectionLabel(text: "Or type one").padding(.top, 10)
        TextField("owner/name, or its address", text: $repoText).font(Face.mono(14)).foregroundStyle(y.ink)
            .autocorrectionDisabled().textInputAutocapitalization(.never)
            .padding(14).background(RoundedRectangle(cornerRadius: 12).fill(y.surfaceHigh))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(y.tileBorder, lineWidth: 1))
        // What the address resolved to, said before anything is connected: the parser accepts a
        // link from anywhere inside a repository, and the price of being that forgiving is that the
        // person gets to see what it understood.
        if !repoText.isEmpty {
            Text(RepoRef.parse(repoText).map { "Will use \($0.slug)" } ?? "No repository in that — paste its address, or type owner/name")
                .font(Face.text(12)).foregroundStyle(RepoRef.parse(repoText) != nil ? y.secondary : y.dim)
        }
        YantraButton(label: busy ? "Checking…" : "Use this repository", tone: .soft,
                     enabled: RepoRef.parse(repoText) != nil && !busy) { Task { await connect() } }
    }

    @ViewBuilder private func make(_ login: String) -> some View {
        let canMake = SyncSettings.method.makesRepos
        SectionLabel(text: "Name").padding(.top, 14)
        Text(canMake
             ? "A new private repository, for tasks only"
             : "This sign-in cannot make repositories — only `repo` can, and a GitHub App's permissions are fixed at registration. GitHub's form opens filled in; make it, install Yantra on it, then add it as one you have.")
            .font(Face.text(12.5)).foregroundStyle(y.muted).fixedSize(horizontal: false, vertical: true)
        TextField("yantra-tasks", text: $newName).font(Face.mono(14)).foregroundStyle(y.ink)
            .autocorrectionDisabled().textInputAutocapitalization(.never)
            .padding(14).background(RoundedRectangle(cornerRadius: 12).fill(y.surfaceHigh))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(y.tileBorder, lineWidth: 1))
            .padding(.top, 8)
        if canMake {
            YantraButton(label: busy ? "Making it…" : "Create the repository", tone: .soft,
                         enabled: !newName.trimmingCharacters(in: .whitespaces).isEmpty && !busy) { Task { await createRepo(login) } }
            Text("Made private, and connected here. Invite people to it once it exists.")
                .font(Face.text(12)).foregroundStyle(y.dim)
        } else {
            // Nothing is attempted and nothing is claimed: the repository appears on GitHub, and is
            // added here afterwards like any other one you already have.
            YantraButton(label: "Make it on GitHub", tone: .soft, mark: .openOut,
                         enabled: !newName.trimmingCharacters(in: .whitespaces).isEmpty) {
                openURL(GitHubAuth.newRepoURL(name: newName.trimmingCharacters(in: .whitespaces)))
                joining = true
                repoText = "\(login)/\(newName.trimmingCharacters(in: .whitespaces))"
            }
        }
    }

    /// Deletes the credential this device holds — the only thing Yantra stores about you.
    ///
    /// This is Yantra's account deletion, in the sense Guideline 5.1.1(v) asks about. The app
    /// creates no account: there is no sign-up, no server and no record of anybody. It signs in
    /// *with* GitHub and keeps one user token so it can push to a repository you already own, so
    /// deleting everything it holds is deleting that token. `GitHubAuth.revokeURL`, offered beside
    /// this, withdraws the authorisation itself at GitHub for every device — the half that is not
    /// ours to delete. See `docs/APP_STORE_SUBMISSION.md`.
    ///
    /// What the account left behind goes with it: the repository list it could see and every
    /// roster it fetched. Which repository each workspace points at stays — as on Android, a
    /// workspace keeps its marker, stops syncing, and carries on when somebody signs in again.
    private func deleteAccountCredential() {
        cancelPolling()
        forgetTyped()
        Keychain.accountToken = nil
        SyncSettings.login = nil
        login = nil
        mine = []
        reposFailed = false
        forkInTheRoad = nil
        People.shared.forgetAccount(workspaceIds: model.allStores.map(\.id))
    }

    /// Loads what this sign-in can see when there is nothing connected to show instead — once on
    /// arrival, and again on Refresh or on coming back to the app.
    private func loadRepos(force: Bool = false) async {
        guard SyncSettings.repo == nil, force || mine.isEmpty, !loadingRepos, login != nil else { return }
        loadingRepos = true
        defer { loadingRepos = false }
        guard let token = await SyncSettings.freshToken() else { return }
        if let listed = await GitHubTransport.repositoryList(token: token) {
            mine = listed; reposFailed = false
        } else {
            reposFailed = true
        }
    }

    private func createRepo(_ login: String) async {
        // Taken before the first wait, so a second tap cannot start a second run.
        guard !busy else { return }
        busy = true; defer { busy = false }
        guard let token = await SyncSettings.freshToken() else {
            note = ("Signed out — sign in again to make a repository", true); return
        }
        switch await GitHubTransport.createRepo(name: newName.trimmingCharacters(in: .whitespaces), token: token) {
        // Built on the reference GitHub sent back rather than on the name that was typed: GitHub
        // normalises names, and pointing the workspace at what somebody typed would push to a
        // repository that is not there.
        case let .ok(ref):
            repoText = ref.slug
            note = ("Made \(ref.slug). Putting your tasks in it…", false)
            busy = false
            // Made private just now, so there is nothing public to ask about.
            await connect(ref, publicOK: true)
        case .exists:
            note = ("You already have a repository called that — join it instead", true)
            joining = true; repoText = "\(login)/\(newName.trimmingCharacters(in: .whitespaces))"
        // Said without naming a sign-in, because a credential narrow enough to sync and too narrow
        // to create a repository is an ordinary thing to hold, and "sign in again" is no use to
        // whoever holds one.
        case .unauthorized:
            note = (SyncSettings.isPasted
                    ? "That token cannot create repositories. Make one on GitHub, then join it here, or sign in."
                    : "This sign-in is not allowed to make repositories. Make one on GitHub, then join it here.", true)
        case let .failed(why):
            note = ("Could not make it: \(why)", true)
        }
    }

    /// Connects, asking first whether this device should adopt the repository or start it.
    ///
    /// The question has to be asked **before** the first merge, not during it. This used to call
    /// `syncNow` straight out, so a device that had seeded a starter workspace and was now joining
    /// a repository that already had one kept both — two Inboxes, two Todays, both claiming the
    /// same system key, and the sync reporting it as "2 conflicts resolved".
    private func connect() async {
        guard let ref = RepoRef.parse(repoText) else { return }
        await connect(ref, publicOK: false)
    }

    /// `publicOK` once the person has said yes to a public repository — asked on every path,
    /// typed or picked, because the list rows were the only place "public" was ever shown.
    private func connect(_ ref: RepoRef, publicOK: Bool) async {
        // Taken before the first wait: `busy` set after `freshToken` let a quick second tap start a
        // second attach on the same store.
        guard !busy else { return }
        busy = true; defer { busy = false }
        guard let token = await SyncSettings.freshToken() else {
            note = ("Signed out — sign in again to connect a repository", true); return
        }
        switch await NetworkActivity.shared.during(NetworkActivity.Words.checking, {
            await GitHubTransport(repo: ref, token: token).check()
        }) {
        case let .ok(canPush, isPublic):
            guard canPush else { note = ("\(ref.slug) exists but Yantra cannot push to it", true); return }
            if isPublic && !publicOK { publicAsk = ref; return }
        case .notFound: note = ("\(ref.slug) is not there, or Yantra has not been given access to it", true); return
        case .unauthorized: note = ("Yantra was not given access to \(ref.slug)", true); return
        case let .failed(e): note = ("Could not reach GitHub: \(e)", true); return
        }
        // The repository is **not** recorded here. `connect` records it once the answer is settled —
        // recording it first meant that leaving the app while the question below was on screen ran
        // an ordinary pass, which merged both workspaces into the repository anyway.
        let (decision, result) = await NetworkActivity.shared.during(NetworkActivity.Words.linking) {
            await SyncSettings.connect(store: model.store, repo: ref, message: "attach")
        }
        model.wake()
        switch decision {
        case .ask:
            // Nothing has been written and nothing recorded; the question carries the reference.
            forkError = nil
            forkInTheRoad = ref
            note = nil
        case .adopt:
            note = result.error.map { ("Could not join: \($0)", true) } ?? ("Joined \(ref.slug) — its tasks are on their way in", false)
        case .push:
            note = result.error.map { ("Could not sync: \($0)", true) } ?? ("Your tasks are now in \(ref.slug)", false)
        }
        // Who can be assigned, asked once, here — the moment the app has a repository and a token
        // for it and is already on the network. Fetching it lazily instead meant a workspace arrived
        // knowing nobody, and "nobody has been loaded yet" and "nobody else can push here" look
        // identical from a picker. It is never allowed to fail the connection: the repository is
        // joined either way, and a roster is something to retry rather than a reason to refuse.
        await People.shared.refresh(workspaceId: "")
    }

    private func adopt(_ ref: RepoRef) async {
        guard !busy else { return }
        busy = true; defer { busy = false }
        note = ("Joining \(ref.slug)…", false)
        let r = await SyncSettings.adoptRepository(store: model.store, repo: ref)
        model.wake()
        if let error = r.error {
            // The question comes back with the reason in it: nothing was replaced, and the choice
            // is still the person's to make.
            note = ("Could not join: \(error)", true)
            forkError = error
            forkInTheRoad = ref
            return
        }
        forkError = nil
        forkInTheRoad = nil
        note = ("This device now shows the tasks in \(ref.slug)", false)
        // The roster for the repository just joined, as `connect` asks for it on the other paths.
        await People.shared.refresh(workspaceId: "")
    }

    /// Both lists, kept **apart** — Android's "Keep both": the repository becomes a workspace of its
    /// own, and this device's workspace stays as it is, unconnected.
    ///
    /// Not a merge into this workspace. That pushed this device's starter set into the shared
    /// repository — a second page claiming `system_key: inbox` among them, so quick capture could
    /// land in either Inbox on every device that syncs it.
    private func keepBoth(_ ref: RepoRef) async {
        guard !busy else { return }
        busy = true; defer { busy = false }
        guard let token = await SyncSettings.freshToken() else { note = ("Signed out — sign in again", true); return }
        let outcome = await NetworkActivity.shared.during(NetworkActivity.Words.linking) {
            await model.addWorkspace(ref, token: token)
        }
        forkInTheRoad = nil
        forkError = nil
        switch outcome {
        case let .added(id, name, _):
            note = ("Added \(name). Your tasks here are untouched.", false)
            await People.shared.refresh(workspaceId: id)
        case let .refused(why):
            note = (why, true)
        }
    }

    private func syncNow() async {
        guard !busy else { return }
        busy = true; defer { busy = false }
        _ = await SyncSettings.syncNow(store: model.store, message: "asked to sync")
        model.wake()
    }
}

struct Note: View {
    let text: String
    var bad = false
    @Environment(\.y) private var y
    var body: some View {
        Text(text).font(Face.text(12.5)).foregroundStyle(y.ink).padding(12).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 10).fill(bad ? y.overdue.opacity(0.14) : y.surfaceHigh))
            // Not by colour alone, and not only for whoever scrolls down to it: a problem says it is
            // one, and every note is read out when it appears or changes.
            .accessibilityLabel(bad ? "Problem: \(text)" : text)
            .onAppear { announce() }
            .onChange(of: text) { _, _ in announce() }
    }

    private func announce() {
        UIAccessibility.post(notification: .announcement, argument: bad ? "Problem: \(text)" : text)
    }
}

/// The question asked before a public repository is linked, on every path that links one.
enum PublicRepo {
    static func warning(_ slug: String) -> String {
        "Anyone can read \(slug). Every task and note Yantra puts there can be read by anyone, and git history keeps it even after you delete it."
    }
}
