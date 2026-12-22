package com.virtualinvestor.runtime;

import com.virtualinvestor.core.auction.Auction;
import com.virtualinvestor.core.auction.AuctionFill;
import com.virtualinvestor.core.auction.AuctionOrder;
import com.virtualinvestor.core.auction.AuctionResult;
import com.virtualinvestor.core.book.IncomingOrder;
import com.virtualinvestor.core.bot.NewsSignal;
import com.virtualinvestor.core.clock.TimeSource;
import com.virtualinvestor.core.clock.WorldClock;
import com.virtualinvestor.core.command.Command;
import com.virtualinvestor.core.domain.OrderType;
import com.virtualinvestor.core.domain.RoundState;
import com.virtualinvestor.core.domain.SessionPhase;
import com.virtualinvestor.core.engine.InstrumentEngine;
import com.virtualinvestor.core.event.GameEvent;
import com.virtualinvestor.core.fundamental.FundamentalModel;
import com.virtualinvestor.core.fundamental.VolatilityState;
import com.virtualinvestor.core.game.LaunchConfig;
import com.virtualinvestor.core.game.MarginManager;
import com.virtualinvestor.core.game.RivalRoster;
import com.virtualinvestor.core.game.RoundLifecycle;
import com.virtualinvestor.core.game.Settlement;
import com.virtualinvestor.core.game.WarmupGenerator;
import com.virtualinvestor.core.instrument.Instrument;
import com.virtualinvestor.core.instrument.InstrumentUniverse;
import com.virtualinvestor.core.instrument.SeriesLister;
import com.virtualinvestor.core.instrument.SeriesSymbols;
import com.virtualinvestor.core.market.Bar;
import com.virtualinvestor.core.news.NewsEngine;
import com.virtualinvestor.core.news.NewsGenerator;
import com.virtualinvestor.core.news.NewsItem;
import com.virtualinvestor.core.news.PlannedNews;
import com.virtualinvestor.core.participant.BotParticipant;
import com.virtualinvestor.core.participant.HumanParticipant;
import com.virtualinvestor.core.participant.Participant;
import com.virtualinvestor.core.participant.TradeGateway;
import com.virtualinvestor.core.random.RandomStreams;
import com.virtualinvestor.core.rules.CircuitBreaker;
import com.virtualinvestor.core.rules.MarketRules;
import com.virtualinvestor.core.rules.OrderValidator;
import com.virtualinvestor.core.rules.ShortSalePolicy;
import com.virtualinvestor.core.rules.ValidationResult;
import com.virtualinvestor.core.session.SessionSchedule;
import com.virtualinvestor.core.session.SessionStateMachine;
import com.virtualinvestor.core.session.SessionTransition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The running round (design D1): composes the framework-free core into one deterministic world.
 * It owns the clock, the fundamental/news/bot simulation, the session, auctions and margin
 * rules, the participant roster and the trade gateway, drains client commands at the top of
 * each tick, and publishes the events it produces to listeners and the durable journal.
 *
 * <p>Single-writer: {@link #step()} runs on one thread; {@link #enqueue(Command)} is the only
 * cross-thread entry.
 */
public final class RunningRound {

    public static final long DEFAULT_STEP_MILLIS = 100L;
    private static final long YEAR_MILLIS = 5_896_800_000L;
    private static final double MARKET_ANNUAL_VOL = 0.30;
    private static final double SECTOR_ANNUAL_VOL = 0.20;
    private static final double VOLATILITY_DECAY = 0.99;
    private static final long QUOTE_REFRESH_TICKS = 50L;
    private static final long RANDOM_NEWS_TICKS = 1500L;
    // Order-flow impact and reversion. Coefficients are per unit flow divided by the
    // instrument's tradeable float (shares), so ~100 shares moves a name ~0.05% permanently
    // and ~0.2% transiently. Tuned via docs/calibration.md (ImpactCalibration).
    private static final double PERMANENT_IMPACT = 5.0;
    private static final double TRANSIENT_IMPACT = 20.0;
    private static final double TRANSIENT_DECAY = 0.97;
    private static final double REVERSION_STRENGTH = 0.02;
    private static final double TOXICITY_FLOW_WEIGHT = 500.0;
    private static final double TOXICITY_VOL_WEIGHT = 0.25;
    private static final double TOXICITY_DECAY = 0.97;
    /** A bot stops and is flattened once its equity falls to this fraction of starting capital. */
    private static final double RISK_FLOOR_FRACTION = 0.20;

    private final String roundId;
    private final long seed;
    private final LaunchConfig config;
    private final long stepMillis;
    private final InstrumentUniverse universe;
    private final WorldClock clock;
    private final FundamentalModel fundamentals;
    private final VolatilityState volatility;
    private final com.virtualinvestor.core.fundamental.FlowToxicity toxicity;
    private final Map<String, InstrumentEngine> engines;
    private final NewsEngine news;
    private final SessionSchedule schedule;
    private final SessionStateMachine session;
    private final MarginManager margin;
    private final RoundLifecycle lifecycle;
    private final WarmupGenerator warmup;
    private final TradeGateway gateway;
    private final CommandQueue commands;
    private final HumanParticipant player;
    /** All humans in join order (player first); mutable pre-start for room joins. */
    private final List<com.virtualinvestor.core.participant.HumanParticipant> humans = new ArrayList<>();
    private final List<com.virtualinvestor.core.participant.HumanParticipant> extraHumans = new ArrayList<>();
    private List<BotParticipant> rivals;
    private final List<BotParticipant> institutions;
    private final List<Participant> participants = new ArrayList<>();
    private List<BotRunner> runners;
    private final long sessionTicks;
    /** Ticker → sector, for routing sector news to its symbols. */
    private final Map<String, String> sectorByTicker = new LinkedHashMap<>();
    /** Index ticker: the only engine macro headlines reach. */
    private String indexTicker = "VNDX";
    private final Map<String, Double> previousPrices;
    private final Map<String, Double> startingCapitals;
    /** Series symbols the makers quote: every future plus options within one step of ATM. */
    private final java.util.Set<String> quotedSeries;
    private final Map<String, MarketRules> marketRules = new LinkedHashMap<>();
    private final Map<String, CircuitBreaker> breakers = new LinkedHashMap<>();
    private final Map<String, ShortSalePolicy> shortPolicies = new LinkedHashMap<>();
    private final List<Consumer<List<GameEvent>>> listeners = new ArrayList<>();
    private final java.util.Set<String> processedCommands = new java.util.LinkedHashSet<>();
    /** Net aggressive flow accumulated this tick, per instrument (positive buy, negative sell). */
    private final Map<String, Double> netFlow = new LinkedHashMap<>();
    /** Cumulative net flow since the round began, per instrument (for observation/tuning). */
    private final Map<String, Double> cumulativeFlow = new LinkedHashMap<>();
    /**
     * Live-bar aggregation (task 2.2): trade prints accumulate into the open 60-tick window
     * per symbol — the same window the warm-up history bars cover — and a {@code BarClosed}
     * is emitted when the window rolls. Bar times continue the history axis so the chart's
     * warm-up bars and live bars share one time scale.
     */
    static final long BAR_TICKS = 60L;
    private final Map<String, BarAccumulator> barWindows = new LinkedHashMap<>();
    private final long barSeconds;
    private final Map<String, Long> barBaseSec = new LinkedHashMap<>();
    /** Shared bar-axis end for symbols without warm-up history (series books). */
    private long historyEndSec = 1_700_000_000L;

    /** One forming OHLCV window. */
    private static final class BarAccumulator {
        final long window;
        double open;
        double high = Double.NEGATIVE_INFINITY;
        double low = Double.POSITIVE_INFINITY;
        double close;
        long volume;

        BarAccumulator(long window, double price, long quantity) {
            this.window = window;
            this.open = price;
            print(price, quantity);
        }

        void print(double price, long quantity) {
            high = Math.max(high, price);
            low = Math.min(low, price);
            close = price;
            volume += quantity;
        }
    }

    private WorldJournal journal = WorldJournal.noop();
    private EventPublisher publisher = EventPublisher.noop();
    private long sequence;
    private boolean warmedUp;
    private Map<String, List<Bar>> history = Map.of();
    private Map<String, Auction> activeAuctions = new LinkedHashMap<>();
    private boolean settled;

    public RunningRound(String roundId, long seed, LaunchConfig config) {
        this(roundId, seed, config, DEFAULT_STEP_MILLIS);
    }

    public RunningRound(String roundId, long seed, LaunchConfig config, long stepMillis) {
        this(roundId, seed, config, stepMillis, List.of());
    }

    /**
     * Round with extra human seats (multiplayer-seats 1.1): each extra human trades
     * as a distinct participant funded equally. Ranked rivals backfill the seats
     * humans leave empty (first-N by roster); solo games are unchanged.
     */
    public RunningRound(String roundId, long seed, LaunchConfig config, long stepMillis,
            List<com.virtualinvestor.core.participant.HumanParticipant> extraHumans) {
        this(roundId, seed, config, stepMillis, extraHumans, "You");
    }

    /**
     * As above with a display name for the first human seat (game-lobby 2.2):
     * rooms show the master's username, solo games keep "You".
     */
    public RunningRound(String roundId, long seed, LaunchConfig config, long stepMillis,
            List<com.virtualinvestor.core.participant.HumanParticipant> extraHumans, String playerName) {
        if (extraHumans.size() > 5) {
            throw new IllegalArgumentException("at most 5 extra humans fit the 6 ranked seats");
        }
        this.roundId = Objects.requireNonNull(roundId, "roundId");
        this.seed = seed;
        this.config = Objects.requireNonNull(config, "config");
        if (stepMillis <= 0L) {
            throw new IllegalArgumentException("stepMillis must be positive");
        }
        this.stepMillis = stepMillis;
        this.barSeconds = Math.max(1L, BAR_TICKS * stepMillis / 1_000L);

        long durationTicks = config.durationTicks(stepMillis);
        this.universe = InstrumentUniverse.withSeries(InstrumentUniverse.defaultUniverse());
        for (Instrument instrument : universe.all()) {
            sectorByTicker.put(instrument.ticker(), instrument.sector());
            if (instrument.isIndex()) {
                indexTicker = instrument.ticker();
            }
        }
        this.clock = new WorldClock(stepMillis, TimeSource.system());
        RandomStreams streams = new RandomStreams(seed);
        this.fundamentals = new FundamentalModel(
                universe, streams, MARKET_ANNUAL_VOL, SECTOR_ANNUAL_VOL, stepMillis, YEAR_MILLIS);
        this.volatility = new VolatilityState(VOLATILITY_DECAY);
        fundamentals.setVolatilityState(volatility);
        // Order-flow impact (design D1-D4): trading moves the latent fundamental, scaled by
        // liquidity (free float), with a reversion pull so the market stays tethered.
        // Liquidity is the tradeable size a normal order is measured against, in shares: a
        // fraction of the free float. This keeps the liquidity scale near 1 for typical
        // instruments, so a few hundred shares move an illiquid name more than a liquid one.
        Map<String, Double> liquidity = new LinkedHashMap<>();
        for (Instrument instrument : universe.all()) {
            double tradeable = Math.max(10_000.0, instrument.freeFloat() * 1_000_000.0);
            liquidity.put(instrument.ticker(), tradeable);
        }
        fundamentals.setOrderFlowImpact(new com.virtualinvestor.core.fundamental.OrderFlowImpact(
                PERMANENT_IMPACT, TRANSIENT_IMPACT, TRANSIENT_DECAY, liquidity));
        fundamentals.setReversionStrength(REVERSION_STRENGTH);
        this.toxicity = new com.virtualinvestor.core.fundamental.FlowToxicity(
                TOXICITY_FLOW_WEIGHT, TOXICITY_VOL_WEIGHT, TOXICITY_DECAY, liquidity);

        this.engines = new LinkedHashMap<>();
        this.previousPrices = new LinkedHashMap<>();
        this.quotedSeries = quotedSeries(universe);
        for (Instrument instrument : universe.all()) {
            engines.put(instrument.ticker(), new InstrumentEngine(instrument.ticker(), instrument.referencePrice()));
            previousPrices.put(instrument.ticker(), instrument.referencePrice());
            if (instrument.isSeries()) {
                // Derivative series: own book and series rules, but no circuit breaker of
                // their own (halts propagate from the underlying) and no short-sale gate
                // (selling is margined, not restricted — enforced in later tasks).
                marketRules.put(instrument.ticker(),
                        MarketRules.forSeries(instrument, config.preset()));
                shortPolicies.put(instrument.ticker(), new ShortSalePolicy(true));
                continue;
            }
            marketRules.put(instrument.ticker(), MarketRules.forInstrument(instrument));
            CircuitBreaker breaker = config.preset().newCircuitBreaker(instrument.referencePrice());
            if (breaker != null) {
                breakers.put(instrument.ticker(), breaker);
            }
            // Equities are shortable; the index is not. Borrow flags gate crowded names.
            shortPolicies.put(instrument.ticker(), config.preset().newShortSalePolicy(!instrument.isIndex(),
                    universe.borrowStatus(instrument.ticker())));
        }

        List<NewsItem> timeline = new NewsGenerator(universe, streams, RANDOM_NEWS_TICKS, 0.30)
                .generate(0L, durationTicks);
        List<PlannedNews> planned = new ArrayList<>(timeline.size());
        for (NewsItem item : timeline) {
            planned.add(new PlannedNews(item, item.tick() + item.resolutionDelayTicks(),
                    item.confirmed(), item.rumorFraction()));
        }
        this.news = new NewsEngine(fundamentals, planned);
        news.setVolatilityState(volatility);

        this.schedule = SessionSchedule.standard(durationTicks);
        this.session = new SessionStateMachine(schedule, 0L);
        this.margin = new MarginManager(config.preset().maintenanceMarginFraction());
        this.lifecycle = new RoundLifecycle(roundId, seed, config);
        this.warmup = new WarmupGenerator(
                new com.virtualinvestor.core.bot.MarketMakerStrategy(0.02, 2.0, 0.001, 500L), stepMillis, 1_000_000.0);
        this.gateway = new TradeGateway();
        for (InstrumentEngine engine : engines.values()) {
            gateway.register(engine);
        }
        this.commands = new CommandQueue();

        this.player = new HumanParticipant("human", playerName, config.startingCapital());
        humans.add(player);
        humans.addAll(extraHumans);
        this.sessionTicks = durationTicks;
        this.institutions = RivalRoster.institutions(config.startingCapital());

        this.startingCapitals = new LinkedHashMap<>();
        rebuildRoster();
    }

    /**
     * Rebuild the ranked roster from the current humans (game-lobby 1.2): rivals
     * backfill first-N, so each join yields the last rival. Pre-start only — nothing
     * has ticked, so fresh runners are identical to constructor-built ones.
     */
    private void rebuildRoster() {
        extraHumans.clear();
        for (com.virtualinvestor.core.participant.HumanParticipant human : humans) {
            if (!human.id().equals(player.id())) {
                extraHumans.add(human);
            }
        }
        rivals = new ArrayList<>(
                RivalRoster.rivals(config.startingCapital()).subList(0, Math.max(0, 6 - humans.size())));
        participants.clear();
        participants.addAll(humans);
        participants.addAll(rivals);
        participants.addAll(institutions);
        for (Participant participant : participants) {
            startingCapitals.putIfAbsent(participant.id(), config.startingCapital());
        }
        runners = buildRunners(sessionTicks);
    }

    /** Hold the built world for a room: the clock stays stopped until master start. */
    public void hold() {
        lifecycle.transitionTo(RoundState.WAITING);
    }

    /**
     * Claim a ranked seat before the clock runs (game-lobby 1.2): appends the human
     * and yields the last roster rival. Refused once ticked and when full.
     */
    public void joinHuman(com.virtualinvestor.core.participant.HumanParticipant human) {
        RoundState state = lifecycle.state();
        if (state != RoundState.CREATED && state != RoundState.WAITING) {
            throw new IllegalStateException("roster is locked once the clock runs: state=" + state);
        }
        if (humans.size() >= 6) {
            throw new IllegalStateException("room is full: 6 ranked seats claimed");
        }
        humans.add(Objects.requireNonNull(human, "human"));
        rebuildRoster();
    }

    /**
     * Route one tick's releases to per-symbol headline signals (news-reading-bots 1.1):
     * company news reaches its symbol, sector news its symbols, macro (and structural)
     * news the index only — so one headline can never fire every engine at once.
     * Pure fold of the release events, so replays agree.
     */
    static Map<String, NewsSignal> routeReleases(List<GameEvent> newsEvents,
            Map<String, String> sectorBySymbol, String indexTicker) {
        Map<String, NewsSignal> signals = new LinkedHashMap<>();
        for (GameEvent event : newsEvents) {
            if (!(event instanceof GameEvent.NewsReleased release)) {
                continue;
            }
            NewsSignal signal = new NewsSignal(release.magnitude(), release.symbol(),
                    release.sector(), release.scope(), release.tier(), release.tick(), release.durationTicks());
            switch (release.scope()) {
                case COMPANY -> {
                    if (release.symbol() != null) {
                        signals.put(release.symbol(), signal);
                    }
                }
                case SECTOR -> sectorBySymbol.forEach((ticker, sector) -> {
                    if (sector != null && sector.equals(release.sector())) {
                        signals.put(ticker, signal);
                    }
                });
                default -> signals.put(indexTicker, signal);
            }
        }
        return signals;
    }

    /** One maker's toxicity response: sensitivity rises and tolerance falls by roster index. */
    private static com.virtualinvestor.core.bot.MarketMakerStrategy makerFor(int index) {
        return new com.virtualinvestor.core.bot.MarketMakerStrategy(0.02, 2.0, 0.001, 500L, 5, 2.0,
                1.0 + 0.5 * index, 4.0 - 0.25 * index);
    }

    private List<BotRunner> buildRunners(long sessionTicks) {
        List<BotRunner> built = new ArrayList<>();
        // Strategies key off bot names, not roster positions, so backfilled subsets
        // behave identically to the same bots in a full roster. Refresh phases
        // stagger by roster index so books don't all move on the same tick.
        for (int i = 0; i < rivals.size(); i++) {
            BotParticipant rival = rivals.get(i);
            built.add(switch (rival.displayName()) {
                case "MARK" -> new BotRunner(rival, null, makerFor(i), QUOTE_REFRESH_TICKS, tickFor("NVDO"), i,
                        sessionTicks, seed);
                case "TIDE" -> new BotRunner(rival,
                        new com.virtualinvestor.core.bot.MomentumStrategy(0.0005, 30L), null, 0L,
                        0.01, 0L, sessionTicks, seed);
                case "LEDGER" -> new BotRunner(rival,
                        new com.virtualinvestor.core.bot.ValueStrategy(0.005, 30L), null, 0L,
                        0.01, 0L, sessionTicks, seed);
                case "BLITZ" -> new BotRunner(rival,
                        new com.virtualinvestor.core.bot.ScalperStrategy(0.0005, 20L), null, 0L,
                        0.01, 0L, sessionTicks, seed);
                case "VULTURE" -> new BotRunner(rival,
                        new com.virtualinvestor.core.bot.NewsHunterStrategy(0.01, 40L, 5.0), null, 0L,
                        0.01, 0L, sessionTicks, seed);
                default -> throw new IllegalArgumentException("unknown rival: " + rival.displayName());
            });
        }
        // Institutions: ATLAS and CROWN provide liquidity; MERIDIAN trades macro news.
        built.add(new BotRunner(institutions.get(0), null, makerFor(rivals.size()), QUOTE_REFRESH_TICKS,
                tickFor("NVDO"), rivals.size(), sessionTicks, seed));
        built.add(new BotRunner(institutions.get(1),
                new com.virtualinvestor.core.bot.MacroReactionStrategy(0.01, 1_000L, 10.0), null, 0L,
                0.01, 0L, sessionTicks, seed));
        built.add(new BotRunner(institutions.get(2), null, makerFor(rivals.size() + 2),
                QUOTE_REFRESH_TICKS, tickFor("NVDO"), rivals.size() + 2, sessionTicks, seed));
        return List.copyOf(built);
    }

    /** The tick size for an instrument, used to snap market-maker quotes onto the grid. */
    private double tickFor(String symbol) {
        return universe.find(symbol).map(Instrument::tickSize).orElse(0.01);
    }

    public void setJournal(WorldJournal journal) {
        this.journal = Objects.requireNonNull(journal, "journal");
    }

    public void setPublisher(EventPublisher publisher) {
        this.publisher = Objects.requireNonNull(publisher, "publisher");
    }

    /**
     * A safe driver entry point: advances one tick, silently doing nothing when the round has
     * settled or is not running (so a scheduled driver does not throw at the close).
     */
    public void stepQuietly() {
        if (settled || clock.state() != com.virtualinvestor.core.clock.WorldClock.State.RUNNING) {
            return;
        }
        step();
    }

    public void addListener(Consumer<List<GameEvent>> listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void enqueue(Command command) {
        commands.enqueue(command);
    }

    /**
     * Rebuild a round from a persisted event history (design D5), for restart recovery. The
     * history is replayed through {@link #step()} from a fresh warm-up so prices, fills and
     * accounts land where the original run left them. Only the tick count and running/paused
     * state need reconstructing; the seed and config reproduce everything else.
     *
     * @param paused whether the round was paused when it stopped
     */
    public void recover(long recoveredTick, boolean paused) {
        start();
        while (clock.tick() < recoveredTick && !settled) {
            step();
        }
        if (paused) {
            clock.pause();
            lifecycle.transitionTo(RoundState.PAUSED);
        }
    }

    /** Begin the round: enter warm-up, generate history and seed books, then run. */
    public void start() {
        lifecycle.transitionTo(RoundState.WARMUP);
        if (!warmedUp) {
            history = new java.util.LinkedHashMap<>(
                    warmup.generateHistory(universe, fundamentals, 60L, 60L, 1_700_000_000L));
            // Listed series open with derived history (same bar count, seed-exact).
            double yearsToBell = sessionTicks * stepMillis / (double) YEAR_MILLIS;
            history.putAll(com.virtualinvestor.core.game.WarmupGenerator.seriesHistory(
                    universe, history, yearsToBell));
            // Open each instrument at its warmed-up fundamental so books and circuit breakers
            // start consistent with the market rather than at the stale reference price.
            for (Instrument instrument : universe.spots()) {
                String symbol = instrument.ticker();
                double open = fundamentals.fundamental(symbol);
                engines.get(symbol).setLastPrice(open);
                previousPrices.put(symbol, open);
                CircuitBreaker breaker = breakers.get(symbol);
                if (breaker != null) {
                    breakers.put(symbol, config.preset().newCircuitBreaker(open));
                }
            }
            // Series books start empty: the market-maker quotes them once continuous
            // trading begins, so warm-up only seeds spot books.
            List<InstrumentEngine> spotEngines = engines.values().stream()
                    .filter(engine -> !SeriesSymbols.isSeriesSymbol(engine.symbol()))
                    .toList();
            warmup.seedBooks(spotEngines, fundamentals,
                    rivals.isEmpty() ? institutions.get(0).id() : rivals.get(0).id());
            warmedUp = true;
            // Anchor the live-bar axis on the history it continues: live window w closes at
            // lastHistoryTime + (w + 1) * barSeconds. Symbols without history (series
            // books, which start empty) anchor to the shared history end instead.
            long historyEndSec = 1_700_000_000L;
            for (Map.Entry<String, List<Bar>> entry : history.entrySet()) {
                List<Bar> bars = entry.getValue();
                if (!bars.isEmpty()) {
                    long last = bars.get(bars.size() - 1).timeSec();
                    barBaseSec.put(entry.getKey(), last);
                    historyEndSec = Math.max(historyEndSec, last);
                }
            }
            this.historyEndSec = historyEndSec;
        }
        session.begin();
        lifecycle.transitionTo(RoundState.RUNNING);
        clock.start();
    }

    /**
     * Advance the world exactly one tick and return the events it produced. The order is fixed
     * and documented: (1) apply queued client commands, (2) advance fundamentals and
     * volatility, (3) advance the session phase (opening/closing auctions run at boundaries),
     * (4) release due news, (5) let the bots act during continuous trading, (6) enforce margin.
     */
    public List<GameEvent> step() {
        if (settled) {
            throw new IllegalStateException("round is settled");
        }
        if (!clock.step()) {
            throw new IllegalStateException("round is not running: state=" + lifecycle.state());
        }
        List<GameEvent> events = new ArrayList<>();
        long tick = clock.tick();

        for (Command command : commands.drain()) {
            events.addAll(applyCommand(command, tick));
        }

        fundamentals.step();
        volatility.step();
        events.add(new GameEvent.Tick(tick, clock.logicalMillis()));

        // Order-flow impact: apply the flow accumulated since the last tick (player commands
        // plus the previous tick's bot trades), then clear it. Bots this tick see and quote
        // around the moved fundamental.
        for (Map.Entry<String, Double> entry : netFlow.entrySet()) {
            if (entry.getValue() != 0.0) {
                fundamentals.applyFlow(entry.getKey(), entry.getValue());
            }
        }
        // Toxicity sees every symbol every tick (zero flow still decays the score).
        for (Instrument instrument : universe.all()) {
            String symbol = instrument.ticker();
            toxicity.observe(symbol, netFlow.getOrDefault(symbol, 0.0),
                    Math.max(0.0, volatility.multiplier(symbol) - 1.0));
        }
        netFlow.clear();


        for (SessionTransition transition : session.advance(tick)) {
            handleTransition(transition, tick, events);
        }

        List<GameEvent> newsEvents = news.advance(tick);
        events.addAll(newsEvents);
        Map<String, NewsSignal> signals = routeReleases(newsEvents, sectorByTicker, indexTicker);

        if (session.phase() == SessionPhase.CONTINUOUS) {
            // Makers quote spot books; takers trade them. Rivals stay equities-only.
            for (Instrument instrument : universe.spots()) {
                String symbol = instrument.ticker();
                InstrumentEngine engine = engines.get(symbol);
                double fundamental = fundamentals.fundamental(symbol);
                double vol = volatility.multiplier(symbol) - 1.0;
                double change = priceChange(symbol, engine.lastPrice());
                Map<String, Double> liveMarks = marks();
                for (BotRunner runner : runners) {
                    // Risk floor: stop and flatten a participant whose equity has hit the floor.
                    double equity = runner.participant().account().equity(liveMarks);
                    if (!runner.stopped() && equity <= config.startingCapital() * RISK_FLOOR_FRACTION) {
                        runner.stop();
                        events.addAll(com.virtualinvestor.core.game.MarginManager.forceClose(
                                runner.participant(), liveMarks, tick));
                        continue;
                    }
                    long netPosition = runner.participant().account().position(symbol).netQty();
                    events.addAll(runner.act(engine, fundamental, vol, change, netPosition, tick, equity,
                            toxicity(symbol), signals.get(symbol),
                            fill -> applyFill(fill, symbol, events, tick)));
                }
            }
            // Makers quote the liquid series subset around derived references; takers
            // never touch series books, so rival strategies stay equities-only.
            Map<String, Double> seriesMarks = marks();
            for (String symbol : quotedSeries) {
                InstrumentEngine engine = engines.get(symbol);
                double reference = seriesReference(symbol, tick);
                if (!Double.isFinite(reference) || reference <= 0.0) {
                    continue;
                }
                for (BotRunner runner : runners) {
                    long netPosition = runner.participant().account().position(symbol).netQty();
                    double equity = runner.participant().account().equity(seriesMarks);
                    events.addAll(runner.quoteSeries(engine, reference, netPosition, tick, equity,
                            fill -> applyFill(fill, symbol, events, tick)));
                }
            }
        }

        for (Instrument instrument : universe.all()) {
            CircuitBreaker breaker = breakers.get(instrument.ticker());
            if (breaker != null) {
                breaker.onPrice(engines.get(instrument.ticker()).lastPrice(), tick);
            }
        }

        Map<String, Double> marks = marks();
        for (Participant participant : participants) {
            events.addAll(margin.enforce(participant, marks, tick));
        }

        events.addAll(postDueFinancing(tick, marks));

        events.addAll(settleDueExpiries(tick, marks));

        events.addAll(formBarEvents(events, tick));

        publish(events);
        return List.copyOf(events);
    }

    /**
     * Fold the step's own trade prints into the open bar windows and close every window
     * the tick has rolled past. A window with no prints stays open until its first print,
     * so a closed bar always reflects real prints, never synthesis.
     */
    private List<GameEvent> formBarEvents(List<GameEvent> events, long tick) {
        long currentWindow = tick / BAR_TICKS;
        List<GameEvent> bars = new ArrayList<>();
        for (GameEvent event : events) {
            if (event instanceof GameEvent.TradePrinted trade) {
                long window = trade.tick() / BAR_TICKS;
                BarAccumulator acc = barWindows.get(trade.symbol());
                if (acc != null && acc.window != window) {
                    // The print rolled into a new window: close the old one first so no
                    // prints are ever dropped, even for symbols that trade sporadically.
                    bars.add(closedBar(trade.symbol(), acc));
                    acc = null;
                }
                if (acc == null) {
                    barWindows.put(trade.symbol(), new BarAccumulator(window, trade.price(), trade.quantity()));
                } else {
                    acc.print(trade.price(), trade.quantity());
                }
            }
        }
        var iterator = barWindows.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            BarAccumulator acc = entry.getValue();
            if (acc.window < currentWindow) {
                bars.add(closedBar(entry.getKey(), acc));
                iterator.remove();
            }
        }
        return bars;
    }

    /** A closed window as the wire-ready bar event, timed on the history axis. */
    private GameEvent.BarClosed closedBar(String symbol, BarAccumulator acc) {
        long base = barBaseSec.getOrDefault(symbol, historyEndSec);
        return new GameEvent.BarClosed(symbol, barInterval(), base + (acc.window + 1L) * barSeconds,
                acc.open, acc.high, acc.low, acc.close, acc.volume, acc.window * BAR_TICKS);
    }

    private String barInterval() {
        return barSeconds >= 60L ? (barSeconds / 60L) + "m" : barSeconds + "s";
    }

    private void handleTransition(SessionTransition transition, long tick, List<GameEvent> events) {
        if (transition.to() == SessionPhase.OPENING_AUCTION || transition.to() == SessionPhase.CLOSING_AUCTION) {
            beginAuction(transition.to(), tick, events);
        }
        if (transition.from() == SessionPhase.OPENING_AUCTION && transition.to() != SessionPhase.OPENING_AUCTION) {
            clearAuction(SessionPhase.OPENING_AUCTION, false, tick, events);
        }
        if (transition.from() == SessionPhase.CLOSING_AUCTION && transition.to() != SessionPhase.CLOSING_AUCTION) {
            clearAuction(SessionPhase.CLOSING_AUCTION, true, tick, events);
        }
        if (transition.to() == SessionPhase.CONTINUOUS) {
            events.add(new GameEvent.SessionOpened(roundId, tick));
        }
        if (transition.to() == SessionPhase.CLOSING_AUCTION) {
            lifecycle.transitionTo(RoundState.CLOSING);
        }
        if (transition.to() == SessionPhase.CLOSED) {
            events.add(new GameEvent.SessionClosed(roundId, tick));
        }
    }

    private void beginAuction(SessionPhase phase, long tick, List<GameEvent> events) {
        activeAuctions = new LinkedHashMap<>();
        for (Instrument instrument : universe.all()) {
            activeAuctions.put(instrument.ticker(), new Auction());
            events.add(new GameEvent.AuctionOpened(instrument.ticker(), phase, tick));
        }
    }

    private void clearAuction(SessionPhase phase, boolean settleAfter, long tick, List<GameEvent> events) {
        for (Instrument instrument : universe.all()) {
            String symbol = instrument.ticker();
            Auction auction = activeAuctions.get(symbol);
            if (auction == null) {
                continue;
            }
            InstrumentEngine engine = engines.get(symbol);
            AuctionResult result = auction.clear(engine.lastPrice());
            if (result.traded()) {
                engine.setLastPrice(result.clearingPrice());
                for (AuctionFill fill : result.fills()) {
                    creditFill(fill.participantId(), symbol, fill.side(), fill.quantity(), fill.price(),
                            events, tick);
                }
            }
            // Every auction order learns its outcome: without a report the
            // client's mirror strands lone-sided orders as working forever.
            for (AuctionOrder order : auction.orders()) {
                long filled = 0L;
                for (AuctionFill fill : result.fills()) {
                    if (fill.orderId().equals(order.id())) {
                        filled += fill.quantity();
                    }
                }
                OrderType type = order.market() ? OrderType.MARKET : OrderType.LIMIT;
                long leaves = order.quantity() - filled;
                if (leaves <= 0L) {
                    events.add(new GameEvent.OrderReport(order.id(), order.participantId(), symbol,
                            order.side(), type, order.quantity(), order.limitPrice(), filled, 0L,
                            com.virtualinvestor.core.domain.OrderStatus.FILLED,
                            com.virtualinvestor.core.domain.OrderEventKind.FILL, null, tick));
                } else {
                    if (filled > 0L) {
                        events.add(new GameEvent.OrderReport(order.id(), order.participantId(), symbol,
                                order.side(), type, order.quantity(), order.limitPrice(), filled, leaves,
                                com.virtualinvestor.core.domain.OrderStatus.PARTIAL,
                                com.virtualinvestor.core.domain.OrderEventKind.PARTIAL_FILL, null, tick));
                    }
                    String reason = result.traded()
                            ? "auction left " + leaves + " unmatched — remainder cancelled"
                            : "auction produced no match — order cancelled";
                    events.add(new GameEvent.OrderReport(order.id(), order.participantId(), symbol,
                            order.side(), type, order.quantity(), order.limitPrice(), filled, 0L,
                            com.virtualinvestor.core.domain.OrderStatus.CANCELLED,
                            com.virtualinvestor.core.domain.OrderEventKind.CANCELLED, reason, tick));
                }
            }
            events.add(new GameEvent.AuctionClosed(
                    symbol, phase, result.clearingPrice(), result.matchedVolume(), tick));
        }
        activeAuctions = new LinkedHashMap<>();
        if (settleAfter) {
            settle(tick, events);
        }
    }

    private void settle(long tick, List<GameEvent> events) {
        Settlement.Result result = Settlement.settle(participants, marks(), startingCapitals, tick, roundId);
        events.addAll(result.events());
        lifecycle.transitionTo(RoundState.SETTLED);
        settled = true;
        clock.stop();
    }

    /**
     * Intra-round expiry sweeps: when the tick reaches an E1/E2 expiry, settle
     * that leg's options for every participant at current marks. Later legs
     * survive; the bell sweep (E3) still runs through full settlement.
     */
    private List<GameEvent> settleDueExpiries(long tick, Map<String, Double> marks) {
        List<GameEvent> events = new ArrayList<>();
        for (int expiry : new int[] {SeriesSymbols.EXPIRY_E1, SeriesSymbols.EXPIRY_E2}) {
            if (tick == SeriesSymbols.expiryTick(expiry, sessionTicks)) {
                events.addAll(Settlement.settleExpiry(participants, marks, tick, expiry));
            }
        }
        return events;
    }

    /**
     * Day-stride financing: once per quarter-session, post rate × debit on every
     * indebted account and borrow fees on every stock short. The interest rate
     * is the preset base scaled by the seat's bank multiplier; borrow fees are
     * the bank's daily rate on short value, doubled for hard-to-borrow names.
     * Pure functions of (balances, rates, tick), so replays agree.
     */
    private List<GameEvent> postDueFinancing(long tick, Map<String, Double> marks) {
        long stride = Math.max(1L, sessionTicks / 4L);
        if (tick <= 0L || tick % stride != 0L) {
            return List.of();
        }
        List<GameEvent> events = new ArrayList<>();
        double base = config.preset().marginDailyRate();
        if (base > 0.0) {
            for (Participant participant : participants) {
                double rate = base * feesFor(participant.id()).marginRateMultiplier();
                if (!(rate > 0.0)) {
                    continue;
                }
                double interest = participant.account().accrueInterest(rate);
                if (interest > 0.0) {
                    events.add(new GameEvent.InterestPosted(participant.id(), interest,
                            participant.account().debit(), tick));
                }
            }
        }
        events.addAll(postDueBorrowFees(tick, marks));
        return events;
    }

    /** Capitalize borrow fees on open stock shorts, one history event per name. */
    private List<GameEvent> postDueBorrowFees(long tick, Map<String, Double> marks) {
        List<GameEvent> events = new ArrayList<>();
        for (Participant participant : participants) {
            double borrowRate = feesFor(participant.id()).borrowFeeDailyRate();
            if (!(borrowRate > 0.0)) {
                continue;
            }
            com.virtualinvestor.core.participant.Account account = participant.account();
            for (com.virtualinvestor.core.participant.Position position : account.positions().values()) {
                if (position.netQty() >= 0L
                        || SeriesSymbols.isSeriesSymbol(position.ticker())) {
                    continue;
                }
                double mark = marks.getOrDefault(position.ticker(), position.avgPrice());
                double multiplier = universe.borrowStatus(position.ticker())
                        == com.virtualinvestor.core.instrument.BorrowStatus.HARD_TO_BORROW ? 2.0 : 1.0;
                double fee = Math.abs(position.netQty()) * mark * borrowRate * multiplier;
                if (account.accrueBorrowFee(fee) > 0.0) {
                    events.add(new GameEvent.BorrowFeePosted(participant.id(), position.ticker(), fee, tick));
                }
            }
        }
        return events;
    }

    /**
     * Game-master early settlement (player-accounts 3.3): close the round now at
     * current marks and publish the settlement events. No-op once settled.
     */
    public List<GameEvent> settleNow() {
        if (settled) {
            return List.of();
        }
        // Honor the lifecycle ladder (RUNNING -> CLOSING -> SETTLED); no step runs
        // between these transitions, so the round simply closes at current marks.
        if (lifecycle.state() == RoundState.PAUSED) {
            lifecycle.transitionTo(RoundState.RUNNING);
        }
        if (lifecycle.state() == RoundState.RUNNING) {
            lifecycle.transitionTo(RoundState.CLOSING);
        }
        List<GameEvent> events = new ArrayList<>();
        settle(clock.tick(), events);
        publish(events);
        return List.copyOf(events);
    }

    /** Credit both counterparties of a fill and record its aggressive flow. */
    private void applyFill(com.virtualinvestor.core.book.Fill fill, String symbol, List<GameEvent> events,
            long tick) {
        creditFill(fill.takerParticipantId(), symbol, fill.takerSide(), fill.quantity(), fill.price(),
                events, tick);
        creditFill(fill.makerParticipantId(), symbol, fill.makerSide(), fill.quantity(), fill.price(),
                events, tick);
        // The taker is the aggressor: buy flow positive, sell flow negative.
        // Series flow stays out of the spot fundamental (no cross-market impact in v1).
        double signed = fill.takerSide() == com.virtualinvestor.core.domain.OrderSide.BUY
                ? fill.quantity() : -fill.quantity();
        if (!SeriesSymbols.isSeriesSymbol(symbol)) {
            netFlow.merge(symbol, signed, Double::sum);
            cumulativeFlow.merge(symbol, signed, Double::sum);
        }
    }

    /** Credit one counterparty of a fill and publish its position and account. */
    private void creditFill(String participantId, String symbol,
            com.virtualinvestor.core.domain.OrderSide side, long quantity, double price,
            List<GameEvent> events, long tick) {
        com.virtualinvestor.core.participant.Account account = participant(participantId).account();
        Optional<SeriesSymbols.SeriesTerms> series = SeriesSymbols.parse(symbol);
        if (series.isPresent() && series.get().kind() == SeriesSymbols.SeriesKind.FUTURE) {
            double marginPerContract = marketRules.get(symbol).initialMarginFraction() * price;
            account.applyFuturesFill(symbol, side, quantity, price, marginPerContract);
        } else if (series.isPresent()) {
            account.applyOptionFill(symbol, side, quantity, price);
        } else {
            account.applyFill(symbol, side, quantity, price);
        }
        // Broker tariffs (player-accounts 5.1): each counterparty pays its own bank's
        // schedule on the fill — percentage of notional for series — deducted from
        // cash and accumulated visibly as fees paid. The notional is clamped so a
        // bad-price fill can never throw mid-accounting and abort the tick
        // (dead-market-makers); with valid books it is always the raw notional.
        if (series.isPresent()) {
            double notional = quantity * price;
            double safeNotional = Double.isFinite(notional) ? Math.max(0.0, notional) : 0.0;
            account.debitFee(feesFor(participantId).feeForSeries(quantity, safeNotional));
        } else {
            account.debitFee(feesFor(participantId).feeFor(quantity));
        }
        com.virtualinvestor.core.participant.Position position = account.position(symbol);
        events.add(new GameEvent.PositionUpdated(participantId, symbol, position.netQty(),
                position.avgPrice(), position.realized(), account.lockedFor(symbol), tick));
        events.add(new GameEvent.AccountUpdated(participantId, account.cash(), account.realizedPnl(),
                account.feesPaid(), account.lockedMargin(), account.debit(), account.interestAccrued(),
                account.restrictedCollateral(), tick));
    }

    private static List<GameEvent> rejected(Command.PlaceOrder place, String reason, long tick) {
        return List.of(new GameEvent.OrderReport(
                place.commandId(), place.participantId(), place.symbol(), place.side(), place.type(),
                place.quantity(), place.price(), 0L, place.quantity(),
                com.virtualinvestor.core.domain.OrderStatus.REJECTED,
                com.virtualinvestor.core.domain.OrderEventKind.REJECTED, reason, tick));
    }

    private List<GameEvent> applyCommand(Command command, long tick) {
        // Idempotency: a retried command with the same id is applied at most once.
        if (!processedCommands.add(command.commandId())) {
            return List.of();
        }
        if (command instanceof Command.PlaceOrder place) {
            SessionPhase phase = session.phase();
            Optional<SeriesSymbols.SeriesTerms> seriesTerms = SeriesSymbols.parse(place.symbol());
            if (seriesTerms.isPresent() && phase != SessionPhase.CONTINUOUS) {
                return rejected(place, "series " + place.symbol()
                        + " trades in continuous trading only", tick);
            }
            if (phase == SessionPhase.OPENING_AUCTION || phase == SessionPhase.CLOSING_AUCTION) {
                Auction auction = activeAuctions.get(place.symbol());
                if (auction != null) {
                    auction.submit(new AuctionOrder(
                            place.commandId(), place.participantId(), place.side(), place.quantity(),
                            place.price(), place.type() == OrderType.MARKET));
                    return List.of(new GameEvent.OrderReport(
                            place.commandId(), place.participantId(), place.symbol(), place.side(), place.type(),
                            place.quantity(), place.price(), 0L, place.quantity(),
                            com.virtualinvestor.core.domain.OrderStatus.WORKING,
                            com.virtualinvestor.core.domain.OrderEventKind.NEW, null, tick));
                }
            }
            if (phase != SessionPhase.CONTINUOUS) {
                return rejected(place, "market is not in continuous trading", tick);
            }
            if (!engines.containsKey(place.symbol())) {
                return rejected(place, "unknown instrument " + place.symbol(), tick);
            }
            CircuitBreaker breaker = breakers.get(place.symbol());
            if (breaker != null && breaker.isHalted(tick)) {
                return rejected(place, "instrument is halted", tick);
            }
            if (seriesTerms.isPresent()) {
                CircuitBreaker underlying = breakers.get(seriesTerms.get().underlying());
                if (underlying != null && underlying.isHalted(tick)) {
                    return rejected(place, "underlying " + seriesTerms.get().underlying() + " is halted",
                            tick);
                }
            }
            ValidationResult validation = OrderValidator.validate(
                    marketRules.get(place.symbol()), place.side(), place.type(), place.price(), place.quantity());
            if (!validation.valid()) {
                return rejected(place, validation.reason(), tick);
            }
            if (seriesTerms.isPresent()) {
                com.virtualinvestor.core.participant.Account account =
                        participant(place.participantId()).account();
                Map<String, Double> liveMarks = marks();
                double price = place.price();
                if (!Double.isFinite(price) || price <= 0.0) {
                    price = engines.get(place.symbol()).lastPrice();
                }
                ValidationResult sized = OrderValidator.checkSeriesSize(seriesTerms.get(), place.side(),
                        place.quantity(), price, account.equity(liveMarks),
                        account.buyingPower(), marketRules.get(place.symbol()).initialMarginFraction());
                if (!sized.valid()) {
                    return rejected(place, sized.reason(), tick);
                }
            }
            if (seriesTerms.isEmpty() && place.side() == com.virtualinvestor.core.domain.OrderSide.BUY) {
                // Margined stock buys (margin-accounts 2.1): the buyer must cover
                // the preset initial fraction from free buying power; the
                // broker lends the rest at fill time.
                double price = place.price();
                if (!Double.isFinite(price) || price <= 0.0) {
                    price = engines.get(place.symbol()).lastPrice();
                }
                com.virtualinvestor.core.participant.Account spotAccount =
                        participant(place.participantId()).account();
                ValidationResult equitySized = OrderValidator.checkEquitySize(place.side(),
                        place.quantity(), price, spotAccount.buyingPower(),
                        config.preset().initialMarginFraction());
                if (!equitySized.valid()) {
                    return rejected(place, equitySized.reason(), tick);
                }
            }
            long netPosition = participant(place.participantId()).account().position(place.symbol()).netQty();
            ValidationResult shorting = shortPolicies.get(place.symbol())
                    .check(place.side(), netPosition, place.quantity());
            if (!shorting.valid()) {
                return rejected(place, shorting.reason(), tick);
            }
            InstrumentEngine engine = engines.get(place.symbol());
            InstrumentEngine.SubmitResult result = engine.submitWithFills(new IncomingOrder(
                    place.commandId(), place.participantId(), place.symbol(), place.side(), place.type(),
                    place.quantity(), place.price()), tick);
            List<GameEvent> events = new ArrayList<>(result.events());
            for (com.virtualinvestor.core.book.Fill fill : result.fills()) {
                applyFill(fill, place.symbol(), events, tick);
            }
            return events;
        }
        if (command instanceof Command.CancelOrder cancel) {
            for (InstrumentEngine engine : engines.values()) {
                List<GameEvent> events = engine.cancel(cancel.orderId(), tick);
                if (!events.isEmpty()) {
                    return events;
                }
            }
            return List.of();
        }
        if (command instanceof Command.ExerciseOption exercise) {
            return exerciseOption(exercise, tick);
        }
        return List.of();
    }

    /**
     * Exercise a net-long option position for cash at the current mark. Success
     * journals the exercise plus fresh position/account frames (no counterparty,
     * no fee); failure journals a terminal rejection report addressed to the
     * command id so the sender can match it like any order report.
     */
    private List<GameEvent> exerciseOption(Command.ExerciseOption exercise, long tick) {
        if (session.phase() != SessionPhase.CONTINUOUS) {
            return List.of(exerciseRejected(exercise, "exercise is available in continuous trading only",
                    tick));
        }
        Optional<SeriesSymbols.SeriesTerms> terms = SeriesSymbols.parse(exercise.symbol());
        if (terms.isEmpty() || !terms.get().isOption()) {
            return List.of(exerciseRejected(exercise, "not an option series: " + exercise.symbol(), tick));
        }
        com.virtualinvestor.core.participant.Account account =
                participant(exercise.participantId()).account();
        if (account.position(exercise.symbol()).netQty() <= 0L) {
            return List.of(exerciseRejected(exercise,
                    "no net-long position to exercise: " + exercise.symbol(), tick));
        }
        // Intrinsic is a function of the *underlying* price now — the same
        // input expiry settlement uses — not the option's own last print.
        Double mark = marks().get(terms.get().underlying());
        if (mark == null || !Double.isFinite(mark) || mark <= 0.0) {
            return List.of(exerciseRejected(exercise,
                    "no underlying mark to exercise against: " + exercise.symbol(), tick));
        }
        long quantity = account.position(exercise.symbol()).netQty();
        double credit = account.exerciseOption(exercise.symbol(), mark);
        double intrinsic = quantity == 0L ? 0.0 : credit / quantity;
        com.virtualinvestor.core.participant.Position position = account.position(exercise.symbol());
        List<GameEvent> events = new ArrayList<>();
        events.add(new GameEvent.OptionExercised(exercise.participantId(), exercise.symbol(), quantity,
                intrinsic, tick));
        events.add(new GameEvent.PositionUpdated(exercise.participantId(), exercise.symbol(),
                position.netQty(), position.avgPrice(), position.realized(), account.lockedFor(exercise.symbol()),
                tick));
        events.add(new GameEvent.AccountUpdated(exercise.participantId(), account.cash(),
                account.realizedPnl(), account.feesPaid(), account.lockedMargin(), account.debit(),
                account.interestAccrued(), account.restrictedCollateral(), tick));
        return events;
    }

    private static GameEvent.OrderReport exerciseRejected(Command.ExerciseOption exercise, String reason,
            long tick) {
        return new GameEvent.OrderReport(
                exercise.commandId(), exercise.participantId(), exercise.symbol(),
                com.virtualinvestor.core.domain.OrderSide.SELL, OrderType.MARKET, 0L, 0.0, 0L, 0L,
                com.virtualinvestor.core.domain.OrderStatus.REJECTED,
                com.virtualinvestor.core.domain.OrderEventKind.REJECTED, reason, tick);
    }

    /** Lookup by id for snapshots and the edge resync path. */
    /** Current flow toxicity per symbol (realistic-liquidity 2.1); makers read it in 2.2. */
    public double toxicity(String symbol) {
        return toxicity.toxicity(symbol);
    }

    /** Fee tariff per participant; absent means no bank, no fees. */
    private final Map<String, FeeSchedule> feeSchedules = new LinkedHashMap<>();

    public void setFeeSchedule(String participantId, FeeSchedule schedule) {
        feeSchedules.put(participantId, java.util.Objects.requireNonNull(schedule, "schedule"));
    }

    private FeeSchedule feesFor(String participantId) {
        return feeSchedules.getOrDefault(participantId, FeeSchedule.none());
    }

    /** The tariff a seat traded under (portfolio-tab 2.1 prices history rows with it). */
    public FeeSchedule feeScheduleOf(String participantId) {
        return feesFor(participantId);
    }

    public Participant participant(String id) {
        for (Participant candidate : participants) {
            if (candidate.id().equals(id)) {
                return candidate;
            }
        }
        throw new IllegalArgumentException("unknown participant: " + id);
    }

    private double priceChange(String symbol, double price) {
        double previous = previousPrices.get(symbol);
        previousPrices.put(symbol, price);
        return previous == 0.0 ? 0.0 : (price - previous) / previous;
    }

    private void publish(List<GameEvent> events) {
        journal.append(events);
        journal.checkpoint(clock.tick());
        sequence += events.size();
        publisher.publish(events, sequence);
        for (Consumer<List<GameEvent>> listener : listeners) {
            listener.accept(events);
        }
    }

    public Map<String, Double> marks() {
        Map<String, Double> marks = new LinkedHashMap<>();
        for (Instrument instrument : universe.all()) {
            marks.put(instrument.ticker(), engines.get(instrument.ticker()).lastPrice());
        }
        return marks;
    }

    /**
     * The liquid series subset makers quote: every future plus, per equity, the calls
     * and puts within one strike step of the listing ATM in every expiry leg.
     * Deterministic per universe; same per-leg cap as before, fanned out.
     */
    static java.util.Set<String> quotedSeries(InstrumentUniverse universe) {
        java.util.Set<String> quoted = new java.util.LinkedHashSet<>();
        for (Instrument equity : universe.equities()) {
            quoted.add(SeriesSymbols.futureSymbol(equity.ticker()));
            double tick = equity.tickSize();
            double step = SeriesLister.strikeStep(equity.referencePrice(), tick);
            double atm = SeriesLister.atmStrike(equity.referencePrice(), tick);
            for (int offset = -1; offset <= 1; offset++) {
                double strike = Math.rint((atm + offset * step) / tick) * tick;
                if (strike > 0.0) {
                    for (int expiry = SeriesSymbols.EXPIRY_E1;
                            expiry <= SeriesSymbols.EXPIRY_BELL;
                            expiry++) {
                        quoted.add(SeriesSymbols.callSymbol(equity.ticker(), strike, expiry));
                        quoted.add(SeriesSymbols.putSymbol(equity.ticker(), strike, expiry));
                    }
                }
            }
        }
        universe.index().ifPresent(index -> quoted.add(SeriesSymbols.futureSymbol(index.ticker())));
        return quoted;
    }

    /**
     * Derived quoting reference for a series: spot for futures, formula premium
     * for options at that series' own expiry tenor (near expiries decay faster).
     */
    private double seriesReference(String symbol, long tick) {
        SeriesSymbols.SeriesTerms terms = SeriesSymbols.parse(symbol)
                .orElseThrow(() -> new IllegalArgumentException("not a listed series: " + symbol));
        long expiryTick = SeriesSymbols.expiryTick(terms.expiry(), sessionTicks);
        double yearsLeft = Math.max(0L, expiryTick - tick) * stepMillis / (double) YEAR_MILLIS;
        double spot = engines.get(terms.underlying()).lastPrice();
        double volatility = universe.find(terms.underlying())
                .map(Instrument::baseVolatility)
                .orElse(0.4);
        return com.virtualinvestor.core.pricing.SeriesMarks
                .seriesReference(terms, spot, yearsLeft, volatility)
                .orElse(Double.NaN);
    }

    public Map<String, List<Bar>> history() {
        return history;
    }

    public Map<String, CircuitBreaker> breakers() {
        return breakers;
    }

    /** The current net aggressive flow accrued this tick (for observation/tests). */
    public Map<String, Double> netFlow() {
        return Map.copyOf(netFlow);
    }

    /** Cumulative net aggressive flow since the round began (for observation/tuning). */
    public Map<String, Double> cumulativeFlow() {
        return Map.copyOf(cumulativeFlow);
    }

    /** The gap between an instrument's fundamental and its reference (impact vs anchor). */
    public double fundamentalGap(String symbol) {
        return fundamentals.fundamental(symbol) - fundamentals.reference(symbol);
    }

    public Map<String, MarketRules> marketRules() {
        return marketRules;
    }

    public Map<String, ShortSalePolicy> shortPolicies() {
        return shortPolicies;
    }

    // ── accessors ──────────────────────────────────────────────────────────

    public String roundId() {
        return roundId;
    }

    public long seed() {
        return seed;
    }

    public LaunchConfig config() {
        return config;
    }

    public long stepMillis() {
        return stepMillis;
    }

    public WorldClock clock() {
        return clock;
    }

    /** Start the clock without the real-time driver (headless / test stepping). */
    public void startClock() {
        clock.start();
    }

    public void pauseClock() {
        clock.pause();
    }

    public void resumeClock() {
        clock.resume();
    }

    public long tick() {
        return clock.tick();
    }

    public RoundState state() {
        return lifecycle.state();
    }

    public RoundLifecycle lifecycle() {
        return lifecycle;
    }

    public InstrumentUniverse universe() {
        return universe;
    }

    public FundamentalModel fundamentals() {
        return fundamentals;
    }

    public VolatilityState volatility() {
        return volatility;
    }

    public Map<String, InstrumentEngine> engines() {
        return engines;
    }

    public SessionStateMachine session() {
        return session;
    }

    public SessionSchedule schedule() {
        return schedule;
    }

    public MarginManager margin() {
        return margin;
    }

    public TradeGateway gateway() {
        return gateway;
    }

    public HumanParticipant player() {
        return player;
    }

    public List<BotParticipant> rivals() {
        return rivals;
    }

    public List<BotParticipant> institutions() {
        return institutions;
    }

    public List<Participant> participants() {
        return participants;
    }

    public int pendingCommands() {
        return commands.size();
    }

    public boolean settled() {
        return settled;
    }
}
