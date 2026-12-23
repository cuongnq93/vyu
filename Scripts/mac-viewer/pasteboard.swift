// TEST ONLY (docs/superpowers/plans/2026-11-05-mac-viewer-3-toolbar-menus-clipboard.md, Task 7): reads and
// writes the loopback test's named pasteboards, the host's (SILL_TEST_PASTEBOARD) and the viewer's
// (-SillViewerPasteboard). Never this Mac's clipboard: it refuses any name not under io.github.cuongnq93.sill.test.
//
// Build:  swiftc -O Scripts/mac-viewer/pasteboard.swift -o $T/pasteboard -framework AppKit
// Run:    $T/pasteboard write NAME TEXT    the text, as another app copies it (no marker)
//         $T/pasteboard read NAME          the text, or nothing (exit 1)
//         $T/pasteboard types NAME         every item's types, one a line
//         $T/pasteboard clear NAME         emptied
//         $T/pasteboard release NAME       given back to the pasteboard server
//         $T/pasteboard writefiles NAME PATH…   the files' URLs with their names as text, as a Finder
//                                               copy carries them (issue #5), unmarked
//         $T/pasteboard readfiles NAME    every file URL's path, one a line, or nothing (exit 1)
import AppKit

let arguments = CommandLine.arguments
func usage() -> Never {
    FileHandle.standardError.write(Data("usage: pasteboard write NAME TEXT | read NAME | types NAME | clear NAME | release NAME | writefiles NAME PATH… | readfiles NAME\n".utf8))
    exit(2)
}
guard arguments.count >= 3 else { usage() }
let name = arguments[2]
guard name.hasPrefix("io.github.cuongnq93.sill.test.") else {
    FileHandle.standardError.write(Data("pasteboard: \(name) is not a test pasteboard (io.github.cuongnq93.sill.test.…)\n".utf8))
    exit(2)
}
let board = NSPasteboard(name: NSPasteboard.Name(name))
switch arguments[1] {
case "write":
    guard arguments.count == 4 else { usage() }
    board.clearContents()
    board.setString(arguments[3], forType: .string)
case "read":
    guard let text = board.string(forType: .string) else { exit(1) }
    print(text)
case "types":
    for item in board.pasteboardItems ?? [] { for type in item.types { print(type.rawValue) } }
case "writefiles":
    guard arguments.count >= 4 else { usage() }
    let urls = arguments[3...].map { URL(fileURLWithPath: $0) }
    board.clearContents()
    var items: [NSPasteboardItem] = []
    for (index, url) in urls.enumerated() {
        let item = NSPasteboardItem()
        item.setString(url.absoluteString, forType: .fileURL)
        if index == 0 { item.setString(urls.map { $0.lastPathComponent }.joined(separator: "\n"), forType: .string) }
        items.append(item)
    }
    board.writeObjects(items)
case "readfiles":
    let options: [NSPasteboard.ReadingOptionKey: Any] = [.urlReadingFileURLsOnly: true]
    guard let urls = board.readObjects(forClasses: [NSURL.self], options: options) as? [URL], !urls.isEmpty else { exit(1) }
    for url in urls { print(url.path) }
case "clear":
    board.clearContents()
case "release":
    board.releaseGlobally()
default:
    usage()
}
