# Changelog

Each version has its own section. The section for the version in `version.properties`
becomes the GitHub release notes automatically.

## 1.2

- **Box fits its content.** The main icon is now part of the grid, so there is no empty area under (or beside) it. The box hugs the icon and the apps, horizontal and vertical.
- **Background opacity slider.** The Solid switch is replaced by an Opacity slider (10-100%). Lower it to see more of your wallpaper; the colour wash fades with it. The editor preview shows a stand-in wallpaper so you can see the effect.
- **Swipe direction option.** Layout > Swipe direction: Auto, Right or Down. Smart Launcher pages sideways, so if swiping right does nothing there, try Down.
- Updates install over 1.1 (same signing key).

## 1.1
- Swipe to open, inside the widget itself: swipe the tile right (or down in vertical mode) and the drawer slides open. Tap still works. No overlay, no service, no extra apps. Needs Android 12+; "Tap only" in the editor keeps home-page swipes untouched.
- Vertical option: the drawer can open downward (upward near the bottom) in columns of six instead of sideways in rows.
- Custom icon: pick any image from your gallery as a slot's main icon, with a colour filter of None, Subtle or Bold. Works on app icons too.
- App size slider (28-52dp) for the sub-apps, default is now smaller so icons breathe inside the box.
- Background options: animated mesh, or a clean solid colour (Black, Graphite, Grey, Slate, Midnight, Wine, Forest, slot colour), frosted or fully opaque.
- Smarter app scan: apps are sorted into 15 genres by name, package and Play category. Genre chips fill the slot with that genre's own apps (fixes chips keeping the previous genre's apps) and filter the app picker, with Add all.
- Same signing key as 1.0, so this installs as an update over it and keeps your slots.

## 1.0
- Rebuilt as a true home-screen widget: no overlay, no background service, no notification, no special permissions.
- Tap a Folder Slot (or the handle next to an app) and the drawer slides open right over the widget with 90Hz spring physics and the animated mesh box.
- Up to 20 apps per slot (main app included). Six apps per row, extra rows open as a full box and flip upward near the bottom of the screen.
- Folder mode and App + sub-apps mode.
- Long-press the widget, then Configure, to edit or switch it in place.
- New app design: big titles, rounded cards, pills, app grid picker with numbered selection, live preview, quick-start presets.
- Fixed signing key so every later version installs as an update over this one.
