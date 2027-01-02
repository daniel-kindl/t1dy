---
colors:
  dark: { background: "#0b100f", band: "#17211d", foreground: "#f1f6f3", muted: "#9aaaa3", line: "#2b3833", stripe: "#35443d", accent: "#10b981", on-accent: "#04211a", in-range: "#34d399", high: "#f8bd45", low: "#ff8f85", now: "#9aaaa3" }
  light: { background: "#f8fbf9", band: "#e6eeea", foreground: "#0d1613", muted: "#4f5f58", line: "#cbd7d1", stripe: "#c3d0ca", accent: "#10b981", on-accent: "#04211a", in-range: "#047857", high: "#a85a00", low: "#b3261e", now: "#4f5f58" }
typography:
  value: { font: "Geist Mono", weight: 500, size: 128px, line: 120px, tracking: -0.07em }
  headline: { font: "Geist", weight: 600, size: 46px, line: 50px, tracking: -0.035em }
  status: { font: "Geist", weight: 600, size: 22px, line: 32px }
  body: { font: "Geist", weight: 400, size: 18px, line: 24px }
  label: { font: "Geist", weight: 400, size: 16px, line: 24px }
  axis: { font: "Geist Mono", weight: 400, size: 15px }
spacing: { base: 4px, edge: 24px }
radius: { control: 16px, dialog: 24px }
sizes: { control-height: 56px, latest-dot: 18px, dot: 6px }
---

# T1Dy design

The owner approved this design for the first phone version on 2026-12-29
(R-066). The approved screens are in
[docs/design/first-phone-version.html](docs/design/first-phone-version.html);
open the file in a browser. Its names and readings are made up. 1 px in the
mockup is 1 dp, or 1 sp for text. It embeds the fonts Geist and Geist Mono
([SIL Open Font License 1.1](android/app/src/main/assets/licenses/geist-OFL.txt)).

## Rules

- **One reading order.** One block of text at the top left, one chart below it.
  Text, chart and buttons share the same left edge.
- **Current reading:** the value, colored by its band, with the trend arrow and
  the unit at its right. The age is below it. There is no word for the band:
  the dot above, in or below the target band shows it without color, and the
  screen reader says it.
- **No current reading:** never show the value as large text. The headline is
  "No reading for 14 minutes", then the cause, then the last value and its time.
  Name a cause only when it is known, else "Reason unknown".
- **Offline with a current reading:** the value stays until it is 10 minutes
  old, with "Phone is offline" as a small note.
- **Buttons** appear only when the person can do something.
- **Accent and band colors are separate tokens** (R-061). Green in the chart
  always means in range. The accent is for buttons.

## Chart

- The last 3 hours. One dot for each reading, colored by its band. Nothing is
  drawn between readings.
- The latest current reading is a large round dot. When no reading is current,
  each dot is grey.
- The target band is a soft area that fades at the left screen edge. A period
  without readings, also in the past, is striped inside the band.
- The scale fits the readings. The band limits are labeled at the right, the
  clock hours and "Now" below.

## Other

- Dark or light follows the phone.
- At large text sizes the unit moves below the value, the chart shows fewer
  labels and the screen scrolls.

## Decision log

- 2026-12-29 approved: timeline with time from left to right and one text block.
- 2026-12-29 approved: colored value and arrow, no band words, round dot.
- 2026-12-29 approved: dot chart over 3 hours, stripes for missing readings.
- 2026-12-29 rejected: big number without a chart; ring that empties in 10 minutes.
- 2026-12-29 rejected: timeline that runs downwards, also without grid.
- 2026-12-29 rejected: status badges and values in the corners ("all over the place").
- 2026-12-29 rejected: triangles for high and low; they look like a second trend arrow.
- 2026-12-29 rejected: line chart and bar chart; chart of only 1 hour; green Now line.
