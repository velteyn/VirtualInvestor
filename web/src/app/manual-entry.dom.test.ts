// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest';
import { mountLaunchPad } from './launchPad';
import { mountLobby } from './lobby';
import type { ServerClient } from '../adapters/serverClient';

afterEach(() => {
  document.body.innerHTML = '';
});

describe('manual entry points', () => {
  it('launch pad shows a Manual link opening a separate tab', () => {
    const root = document.createElement('div');
    document.body.appendChild(root);
    mountLaunchPad(root, {} as ServerClient, { onStarted: () => undefined });
    const link = root.querySelector<HTMLAnchorElement>('#vi-manual');
    expect(link).not.toBeNull();
    expect(link?.getAttribute('href')).toContain('manual.html');
    expect(link?.getAttribute('target')).toBe('_blank');
    expect(link?.getAttribute('rel')).toContain('noopener');
  });

  it('lobby header shows a Manual link that leaves game state intact', async () => {
    const root = document.createElement('div');
    document.body.appendChild(root);
    const client = { liveGames: vi.fn(async () => []) } as unknown as ServerClient;
    mountLobby(root, client, { onStarted: () => undefined }, { username: 'tester' });
    const link = root.querySelector<HTMLAnchorElement>('#vi-manual');
    expect(link).not.toBeNull();
    expect(link?.getAttribute('target')).toBe('_blank');
    expect(link?.getAttribute('rel')).toContain('noopener');
    // Let the lobby's own async refresh settle before snapshotting.
    await new Promise((resolve) => setTimeout(resolve, 0));
    await new Promise((resolve) => setTimeout(resolve, 0));
    const before = root.innerHTML;
    link?.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
    // The lobby keeps its state: player badge, log-out, and games table.
    expect(root.innerHTML).toBe(before);
    expect(root.querySelector('#vi-games')).not.toBeNull();
    expect(root.textContent ?? '').toContain('tester');
  });
});
