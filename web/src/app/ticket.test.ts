import { describe, expect, it } from 'vitest';
import {
  exercisePreview,
  initialMarginForPreset,
  isSeriesSymbol,
  marginDailyRateForPreset,
  previewSpotMargin,
  seriesRiskLabel,
  ladderRows,
  lockFor,
  maxAffordable,
  maxAffordableSeries,
  needsConfirm,
  parseSeriesSymbol,
  previewQuote,
  previewSeries,
  releaseOn,
  rememberedQty,
  rememberQty,
  touchPriceFor,
  type BankTerms,
} from './ticket';

const BANK: BankTerms = { feePerShare: 0.01, ticketMinimum: 2.0, seriesRate: 0.001, seriesMinimum: 1.0, marginRateMultiplier: 1.0, borrowFeeDailyRate: 0.0 };

describe('previewQuote', () => {
  it('adds cost and per-share fee', () => {
    const quote = previewQuote(500, 640, 1_000_000, BANK);
    expect(quote.cost).toBe(320_000);
    expect(quote.fee).toBe(5);
    expect(quote.affordable).toBe(true);
  });

  it('binds the ticket minimum', () => {
    const quote = previewQuote(30, 640, 1_000_000, BANK);
    expect(quote.fee).toBe(2.0);
  });

  it('refuses what cash cannot cover', () => {
    const quote = previewQuote(500, 640, 100, BANK);
    expect(quote.affordable).toBe(false);
  });
});

describe('parseSeriesSymbol', () => {
  it('round-trips futures, calls and puts', () => {
    expect(parseSeriesSymbol('NVDO-F')).toMatchObject({ kind: 'FUTURE', underlying: 'NVDO', expiry: 3 });
    expect(parseSeriesSymbol('NVDO-C640')).toMatchObject({ kind: 'CALL', underlying: 'NVDO', strike: 640, expiry: 3 });
    expect(parseSeriesSymbol('NVDO-P640.5')).toMatchObject({ kind: 'PUT', underlying: 'NVDO', strike: 640.5, expiry: 3 });
  });

  it('parses expiry legs with bare defaulting to the bell', () => {
    expect(parseSeriesSymbol('NVDO-C640-E1')).toMatchObject({ kind: 'CALL', strike: 640, expiry: 1 });
    expect(parseSeriesSymbol('NVDO-P640-E2')).toMatchObject({ kind: 'PUT', strike: 640, expiry: 2 });
    expect(parseSeriesSymbol('NVDO-C640-E3')).toMatchObject({ kind: 'CALL', strike: 640, expiry: 3 });
    expect(parseSeriesSymbol('NVDO-C640-E4')).toBeNull();
  });

  it('rejects spots and garbage', () => {
    expect(parseSeriesSymbol('NVDO')).toBeNull();
    expect(parseSeriesSymbol('NOPE')).toBeNull();
    expect(parseSeriesSymbol('NVDO-X640')).toBeNull();
    expect(parseSeriesSymbol('NVDO-C')).toBeNull();
    expect(parseSeriesSymbol('nvdo-f')).toBeNull();
    expect(isSeriesSymbol('NVDO-F')).toBe(true);
    expect(isSeriesSymbol('NVDO')).toBe(false);
  });
});

describe('previewSeries', () => {
  it('approves an affordable future with margin lock', () => {
    const meta = parseSeriesSymbol('NVDO-F', 0.5)!;
    const preview = previewSeries(5, 640, 'BUY', meta, BANK, 100_000, 100_000);
    expect(preview.notional).toBe(3_200);
    expect(preview.fee).toBeCloseTo(3.2, 9);
    expect(preview.lock).toBe(1_600);
    expect(preview.affordable).toBe(true);
  });

  it('refuses futures notional above equity', () => {
    const meta = parseSeriesSymbol('NVDO-F', 0.5)!;
    const preview = previewSeries(500, 640, 'BUY', meta, BANK, 100_000, 100_000);
    expect(preview.affordable).toBe(false);
    expect(preview.reason).toContain('exceeds equity');
  });

  it('refuses futures the margin cannot cover', () => {
    const meta = parseSeriesSymbol('NVDO-F', 0.9)!;
    const preview = previewSeries(100, 640, 'BUY', meta, BANK, 1_000_000, 10_000);
    expect(preview.affordable).toBe(false);
    expect(preview.reason).toContain('margin');
  });

  it('prices a long call by premium', () => {
    const meta = parseSeriesSymbol('NVDO-C640', 0.5)!;
    const affordable = previewSeries(5, 12, 'BUY', meta, BANK, 100_000, 100_000);
    expect(affordable.affordable).toBe(true);
    expect(affordable.notional).toBe(60);
    const broke = previewSeries(5, 12, 'BUY', meta, BANK, 100_000, 10);
    expect(broke.affordable).toBe(false);
    expect(broke.reason).toContain('buying power');
  });

  it('covers short puts on strike exposure', () => {
    const meta = parseSeriesSymbol('NVDO-P640', 0.5)!;
    const blocked = previewSeries(1_000, 5, 'SELL', meta, BANK, 1_000_000, 100_000);
    expect(blocked.affordable).toBe(false);
    expect(blocked.reason).toContain('margin');
    const allowed = previewSeries(10, 5, 'SELL', meta, BANK, 1_000_000, 100_000);
    expect(allowed.affordable).toBe(true);
    expect(allowed.lock).toBe(0.5 * 640 * 10);
  });
});

describe('maxAffordableSeries', () => {
  it('caps futures by notional and margin', () => {
    const meta = parseSeriesSymbol('NVDO-F', 0.5)!;
    expect(maxAffordableSeries('BUY', 640, meta, 100_000, 100_000)).toBe(156);
    expect(maxAffordableSeries('BUY', 640, meta, 100_000, 1_000)).toBe(3);
  });

  it('sizes options by premium and strike cover', () => {
    const call = parseSeriesSymbol('NVDO-C640', 0.5)!;
    expect(maxAffordableSeries('BUY', 12, call, 100_000, 1_000)).toBe(83);
    const put = parseSeriesSymbol('NVDO-P640', 0.5)!;
    expect(maxAffordableSeries('SELL', 5, put, 100_000, 100_000)).toBe(312);
  });

  it('returns zero for unusable prices', () => {
    const meta = parseSeriesSymbol('NVDO-F', 0.5)!;
    expect(maxAffordableSeries('BUY', 0, meta, 100_000, 100_000)).toBe(0);
    expect(maxAffordableSeries('BUY', NaN, meta, 100_000, 100_000)).toBe(0);
  });
});

describe('sizing memory and touch pricing', () => {
  it('remembers quantities per symbol', () => {
    const store = new Map<string, string>();
    const storage = {
      getItem: (key: string) => store.get(key) ?? null,
      setItem: (key: string, value: string) => { store.set(key, value); },
    };
    expect(rememberedQty(storage, 'NVDO', 100)).toBe(100);
    rememberQty(storage, 'NVDO', 50);
    expect(rememberedQty(storage, 'NVDO', 100)).toBe(50);
    expect(rememberedQty(storage, 'NVDO-F', 100)).toBe(100);
  });

  it('prefers the touch, falls back to the mark', () => {
    expect(touchPriceFor('BUY', { bid: 639, ask: 641 }, 640)).toBe(641);
    expect(touchPriceFor('SELL', { bid: 639, ask: 641 }, 640)).toBe(639);
    expect(touchPriceFor('BUY', undefined, 640)).toBe(640);
    expect(touchPriceFor('BUY', undefined, NaN)).toBe(0);
  });

  it('floors whole lots', () => {
    expect(maxAffordable(10_000, 640)).toBe(15);
  });
});

describe('ladderRows', () => {  const chain = [
    { ticker: 'NVDO-C620-E1', strike: 620, referencePrice: 20, expiry: 1 },
    { ticker: 'NVDO-C640', strike: 640, referencePrice: 5, expiry: 3 },
    { ticker: 'NVDO-C640-E1', strike: 640, referencePrice: 2, expiry: 1 },
    { ticker: 'NVDO-P640', strike: 640, referencePrice: 6, expiry: 3 },
  ];

  it('prefers live marks over references and sorts by strike', () => {
    const rows = ladderRows(true, chain, new Map([['NVDO-C640', 8]]), 665, 3);
    expect(rows.map((r) => r.ticker)).toEqual(['NVDO-C640']);
    expect(rows[0].premium).toBe(8);
    expect(rows[0].itm).toBe(true);
    expect(rows[0].breakeven).toBe(648);
    expect(rows[0].bid).toBeNull();
  });

  it('filters by expiry leg', () => {
    const rows = ladderRows(true, chain, new Map(), 665, 1);
    expect(rows.map((r) => r.ticker)).toEqual(['NVDO-C620-E1', 'NVDO-C640-E1']);
    expect(rows[1].breakeven).toBe(642);
  });

  it('reads bid/ask from the touch and computes put breakeven', () => {
    const rows = ladderRows(false, chain,
      new Map(), 600, 3, new Map([['NVDO-P640', { bid: 5.5, ask: 6.5 }]]));
    expect(rows.length).toBe(1);
    expect(rows[0].bid).toBe(5.5);
    expect(rows[0].ask).toBe(6.5);
    expect(rows[0].breakeven).toBe(634);
    expect(rows[0].itm).toBe(true);
  });

  it('marks OTM rows and handles missing underlying marks', () => {
    const rows = ladderRows(false, chain, new Map(), NaN, 3);
    expect(rows.length).toBe(1);
    expect(rows[0].itm).toBe(false);
  });
});

describe('exercisePreview', () => {
  it('prices ITM exercise for calls and puts', () => {
    expect(exercisePreview(parseSeriesSymbol('NVDO-C640-E1')!, 652, 5))
      .toEqual({ intrinsic: 12, credit: 60 });
    expect(exercisePreview(parseSeriesSymbol('NVDO-P640')!, 630, 2))
      .toEqual({ intrinsic: 10, credit: 20 });
  });

  it('pays zero for OTM exercise', () => {
    expect(exercisePreview(parseSeriesSymbol('NVDO-C640')!, 600, 5))
      .toEqual({ intrinsic: 0, credit: 0 });
  });

  it('rejects non-options, bad marks and flat books', () => {
    expect(exercisePreview(parseSeriesSymbol('NVDO-F')!, 652, 5)).toBeNull();
    expect(exercisePreview(null, 652, 5)).toBeNull();
    expect(exercisePreview(parseSeriesSymbol('NVDO-C640')!, NaN, 5)).toBeNull();
    expect(exercisePreview(parseSeriesSymbol('NVDO-C640')!, 652, 0)).toBeNull();
    expect(exercisePreview(parseSeriesSymbol('NVDO-C640')!, 652, -3)).toBeNull();
  });
});

describe('seriesRiskLabel', () => {
  it('caps long-option loss at premium plus fee', () => {
    expect(seriesRiskLabel('BUY', 'CALL', 60, 2, 0)).toBe('max loss $62.00');
  });

  it('locks margin for futures', () => {
    expect(seriesRiskLabel('BUY', 'FUTURE', 6400, 6.4, 1280)).toBe('margin $1280 locked');
  });

  it('warns shorts that losses are uncapped', () => {
    expect(seriesRiskLabel('SELL', 'PUT', 65, 2, 3200)).toBe('margin $3200 locked — losses uncapped');
  });
});

describe('needsConfirm', () => {
  it('stays one-click below every threshold', () => {
    expect(needsConfirm({ notional: 1000, buyingPower: 100_000, margined: false, offTouchFraction: 0 }))
      .toEqual([]);
  });

  it('fires SIZE above 25% of buying power', () => {
    expect(needsConfirm({ notional: 30_000, buyingPower: 100_000, margined: false, offTouchFraction: 0 }))
      .toEqual(['SIZE']);
  });

  it('fires MARGIN for margined legs', () => {
    expect(needsConfirm({ notional: 100, buyingPower: 100_000, margined: true, offTouchFraction: 0 }))
      .toEqual(['MARGIN']);
  });

  it('fires OFFMARKET past 5% off touch', () => {
    expect(needsConfirm({ notional: 100, buyingPower: 100_000, margined: false, offTouchFraction: 0.08 }))
      .toEqual(['OFFMARKET']);
  });

  it('stacks every firing rule', () => {
    expect(needsConfirm({ notional: 50_000, buyingPower: 100_000, margined: true, offTouchFraction: 0.2 }))
      .toEqual(['SIZE', 'MARGIN', 'OFFMARKET']);
  });
});

describe('transmit lock', () => {
  it('locks on transmit and releases on its own terminal report', () => {
    const locked = lockFor('tk-1');
    expect(locked.locked).toBe(true);
    expect(releaseOn(locked, 'filled', 'tk-1').locked).toBe(false);
    expect(releaseOn(locked, 'timeout', 'tk-1').locked).toBe(false);
  });

  it('ignores foreign tokens', () => {
    const locked = lockFor('tk-1');
    expect(releaseOn(locked, 'filled', 'tk-2')).toBe(locked);
  });
});

describe('preset margin mirrors', () => {
  it('pins fractions and daily rates', () => {
    expect(initialMarginForPreset('REALISTIC')).toBe(0.5);
    expect(initialMarginForPreset('HARDCORE')).toBe(0.5);
    expect(initialMarginForPreset('ARCADE')).toBe(0.25);
    expect(initialMarginForPreset('unknown')).toBe(0.5);
    expect(marginDailyRateForPreset('REALISTIC')).toBe(0.001);
    expect(marginDailyRateForPreset(undefined)).toBe(0.001);
  });
});

describe('previewSpotMargin', () => {
  const FEE = { feePerShare: 0.01, ticketMinimum: 2.0 };

  it('allows 2x buys and reports the loan', () => {
    const quote = previewSpotMargin(200, 100, 'BUY', 10_100, 0, 0.5, FEE);
    expect(quote.affordable).toBe(true);
    expect(quote.borrow).toBe(9_900);
  });

  it('needs no loan inside cash', () => {
    const quote = previewSpotMargin(50, 100, 'BUY', 10_000, 0, 0.5, FEE);
    expect(quote.affordable).toBe(true);
    expect(quote.borrow).toBe(0);
  });

  it('rejects beyond the initial fraction with the server reason', () => {
    const quote = previewSpotMargin(201, 100, 'BUY', 10_000, 0, 0.5, FEE);
    expect(quote.affordable).toBe(false);
    expect(quote.reason).toContain('margin');
  });

  it('lets shorts through on fee alone', () => {
    const quote = previewSpotMargin(100, 100, 'SELL', 10_000, 0, 0.5, FEE);
    expect(quote.affordable).toBe(true);
    expect(quote.borrow).toBe(0);
  });
});
