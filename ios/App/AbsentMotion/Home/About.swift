import AmApp
import SwiftUI
import WebKit

struct AppLogo: View {
    let size: CGFloat

    var body: some View {
        RoundedRectangle(cornerRadius: size * 0.22, style: .continuous).fill(Color(argb: Int32(bitPattern: 0xFFFF5A36))).box(size)
            .overlay { Icon(AdaptiveKt.LogoMark, size, .white) }.accessibilityHidden(true)
    }
}

struct AboutScreen: View {
    let settings: AppSettings
    let close: () -> Void
    @State private var licences = false
    @State private var whatsNew = false

    var body: some View {
        ZStack {
            if licences { LicencesPage { licences = false }.transition(.move(edge: .trailing)) }
            else { AboutPage(close: close, licences: { licences = true }, whatsNew: { whatsNew = true }) }
        }
        .animation(.slide, value: licences)
        .layer(whatsNew) { CurrentNotes(settings: settings) { whatsNew = false } }
    }
}

private struct AboutPage: View {
    let close: () -> Void
    let licences: () -> Void
    let whatsNew: () -> Void
    @Environment(\.layoutDirection) private var direction
    @Environment(\.openURL) private var openURL

    var body: some View {
        let version = IosPlatformKt.appVersion()
        let notes = WhatsNewNotes.shared.currentName(context: Desk.shared.context)
        Page(tr(R.settings_about), closing: true, back: close) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 16) {
                    VStack(alignment: .leading, spacing: 2) {
                        label("Frey Motion", 26, Am.Navy, .bold)
                        if !version.isEmpty { label(tr(Tier.shared.compatible ? R.about_version_compatible : R.about_version, isolated(version, direction)), 14, Am.HomeMid) }
                        if let notes {
                            Press(tr(R.whats_new_see, WhatsNewNotes.shared.key(versionName: version) ?? notes), scale: 0.97, action: whatsNew) {
                                label(tr(R.whats_new_see, WhatsNewNotes.shared.key(versionName: version) ?? notes), 15, Am.OnNavy, .medium).padding(.horizontal, 20).padding(.vertical, 10).frame(minHeight: 44).background(Am.Navy, in: Capsule())
                            }
                            .padding(.top, 14)
                        }
                    }
                    Spacer(minLength: 0)
                    AppLogo(size: 104)
                }
                .padding(.top, 24)
                body(tr(R.about_licence_line)).padding(.top, 20)
                body(tr(R.about_independent_note)).padding(.top, 12)
                body(tr(R.about_compatibility_note)).padding(.top, 12)
                if let note = SettingsHostKt.compatibleAboutNote() { body(note).padding(.top, 12) }
                Press(tr(R.open_source_licences), scale: 0.98, action: licences) {
                    HStack {
                        label(tr(R.open_source_licences), 14, Am.HomeInk).wide(.leading)
                        Icon(HomeIcons.shared.ChevronRight, 24, Am.HomeMid)
                    }
                    .padding(.leading, 15).padding(.trailing, 7).frame(height: 44).background(Am.Card, in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                }
                .padding(.top, 12)
                link("Baseado em AbsentMotion", AboutScreenKt.HOME_PAGE).padding(.top, 24)
                .padding(.bottom, 24)
            }
        }
    }

    private func body(_ text: String) -> some View { label(text, 14, Am.HomeInk).lineSpacing(4).wide(.leading).multilineTextAlignment(.leading) }

    private func link(_ text: String, _ url: String) -> some View {
        Press(text, scale: 0.98, action: { openLink(url, openURL) }) {
            VStack(alignment: .leading, spacing: 2) {
                label(text, 12, Am.HomeMid)
                label(url, 14, Am.Accent).underline()
            }
            .wide(.leading).padding(.vertical, 4)
        }
    }
}


