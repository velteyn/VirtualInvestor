/**
 * Manual page entry (game-manual): renders the static guide from
 * manual-content into #manual. Deliberately standalone — no API calls, no
 * socket, no charting library — so the guide opens logged-out, mid-round,
 * or offline in a separate browser tab.
 */
import './styles.css';
import { MANUAL_SECTIONS } from './app/manual-content';

const root = document.getElementById('manual');
if (root === null) {
  throw new Error('VirtualInvestor manual: #manual container not found');
}

const nav = MANUAL_SECTIONS.map(
  (section) => `<li><a href="#${section.id}">${section.title}</a></li>`,
).join('');

const sections = MANUAL_SECTIONS.map(
  (section) => `<section id="${section.id}" class="vi-manual-section"><h2>${section.title}</h2>${section.body}</section>`,
).join('');

root.innerHTML = `
  <div class="vi-manual">
    <p class="vi-manual-kicker">Virtual Inve$tor — player manual</p>
    <h1>How to play</h1>
    <nav class="vi-manual-nav" aria-label="Manual chapters"><ol>${nav}</ol></nav>
    ${sections}
  </div>`;
