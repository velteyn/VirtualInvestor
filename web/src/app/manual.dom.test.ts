// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { MANUAL_SECTIONS } from './manual-content';

describe('manual page', () => {
  it('renders every section with a matching nav anchor', async () => {
    const root = document.createElement('div');
    root.id = 'manual';
    document.body.appendChild(root);
    await import('../manual');
    for (const section of MANUAL_SECTIONS) {
      const el = document.querySelector(`#${section.id}`);
      expect(el).not.toBeNull();
      expect(el?.querySelector('h2')?.textContent).toBe(section.title);
      const anchor = document.querySelector(`.vi-manual-nav a[href="#${section.id}"]`);
      expect(anchor).not.toBeNull();
    }
    document.body.innerHTML = '';
  });

  it('section ids are unique', () => {
    const ids = MANUAL_SECTIONS.map((section) => section.id);
    expect(new Set(ids).size).toBe(ids.length);
  });
});
