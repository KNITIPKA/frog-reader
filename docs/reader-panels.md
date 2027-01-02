# Reader panels

The Contents, Saved and Settings panels of the reader open from its bottom bar. Books and PDF use the
same parts. How they look is in [design-system.md](design-system.md).

## Opening and resizing

Two options in App settings → Reading, both off by default:

- **Show handle in collapsed menu** keeps the handle above the bar while the menu is visible and the
  panels are closed. An open panel always shows it, and hiding the menu always hides it.
- **Expand panels on swipe** lets a drag up inside a panel expand it before its content scrolls. A
  drag down first returns the content to its top and then lowers the panel. When it is off, the
  content scrolls and the panel keeps its height.

Dragging the handle changes the height in any case. Tapping it opens the last panel, expands a compact
one or returns an expanded one to compact height. Android Back closes the panel before leaving the
book. Fast finger movements are added up and drawn once per frame.

Both options belong to the app, not to a book, and are in settings backups.

## Settings of the text

Font size, side margins, line spacing and paragraph spacing have a minus and a plus. Holding a button
takes the first step after 200 ms, then one every 100 ms, and after five of them every 60 ms. Letting
go, starting to scroll or reaching the end stops it without an extra step.

- Side margins go from 0 to 48 dp in steps of 4 dp and are shown as 0 to 12. The old Narrow, Normal
  and Wide values still mean 10, 20 and 34 dp.
- Two columns become one on a narrow screen or with large text.
- Reading, measuring, page cutting and linked documents take the same bounded value, and it is saved
  for the book.

The page counter has four choices: no number, the page, the page of the total, and the pages left in
the chapter. Each is drawn as the foot of a page with the numbers of this very book. Until the pages
are counted there is a dash instead of a number. A page shared by two chapters is counted the same way
as in the printed footer.

Choice rows use the [segmented control](segmented-controls.md).
