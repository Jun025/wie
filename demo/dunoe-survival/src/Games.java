/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 *
 * The games of the collection, in the order of their codes. A new game is one file under games/ and two lines
 * here, each in its place by code: its row in rows() and its case in make() (../README.md).
 *
 * The list is a table, not the games: a row is what the hub shows of a game before anyone picks it (its code,
 * name, seats and where it is filed), and the game itself is only made when it is picked or when its row first
 * comes on screen (its mark is drawn by the game's own pieces). Starting the collection therefore makes no game
 * at all, however many there are: loading a game's class is what took the time (the engine reads the jar's
 * directory for each one). ../test/HubCheck.java holds every row to what its game says of itself.
 */

final class Games {
    private Games() {}

    /** One line of the list. */
    static final class Row {
        private final int id, seats, tags;
        private final String name;
        private final Hub hub;
        private Game game;

        Row(Hub hub, int id, String name, int seats, int kind, int also, int bundle) {
            this.hub = hub;
            this.id = id;
            this.name = name;
            this.seats = seats;
            tags = Game.tags(kind, also, bundle);
        }

        int id() {
            return id;
        }

        String name() {
            return name;
        }

        /** How many play: the game's own word once it is made (울타리 땅따먹기 sits two or three), the table's before. */
        int seats() {
            return game == null ? seats : game.seats();
        }

        int kind() {
            return tags & 15;
        }

        int also() {
            return tags >> 4 & 15;
        }

        int bundle() {
            return tags >> 8;
        }

        int tint() {
            return Ui.KIND[kind() - 1];
        }

        boolean made() {
            return game != null;
        }

        /** The game, made on the first call. */
        Game game() {
            if (game == null) {
                game = make(id);
                game.hub = hub;
            }
            return game;
        }
    }

    /**
     * The list for a hub: every row, no game made yet. A row is the game's code, name, seats (the person included),
     * kind, one more kind it is also found under (0 = none) and the bundle it came in.
     */
    static Row[] rows(Hub h) {
        return new Row[] {
            new Row(h, 1, "일곱 상자", 2, Game.MIND, 0, Game.BUNDLE1),
            new Row(h, 2, "열셋 저울", 7, Game.SENSE, 0, Game.BUNDLE1),
            new Row(h, 3, "기억 족보", 4, Game.MEMORY, 0, Game.BUNDLE1),
            new Row(h, 4, "합 네모 찾기", 4, Game.CALC, 0, Game.BUNDLE1),
            new Row(h, 5, "꽝 회전판", 6, Game.DEDUCE, Game.SENSE, Game.BUNDLE1),
            new Row(h, 6, "한계 카드", 5, Game.BET, Game.AUCTION, Game.BUNDLE1),
            new Row(h, 7, "모양 경매 빙고", 8, Game.AUCTION, 0, Game.BUNDLE1),
            new Row(h, 8, "동전 항아리", 4, Game.MEMORY, Game.MIND, Game.BUNDLE1),
            new Row(h, 9, "동물 카드 장기", 2, Game.SPACE, 0, Game.BUNDLE1),
            new Row(h, 10, "울타리 땅따먹기", 2, Game.SPACE, 0, Game.BUNDLE1),
            new Row(h, 11, "입찰 오목", 2, Game.SPACE, Game.AUCTION, Game.BUNDLE1),
            new Row(h, 12, "수식 신호등", 2, Game.CALC, Game.DEDUCE, Game.BUNDLE1),
            new Row(h, 13, "블록 세기", 4, Game.CALC, 0, Game.BUNDLE1),
            new Row(h, 14, "보석 바꿔치기", 9, Game.DEDUCE, Game.SENSE, Game.BUNDLE1),
            new Row(h, 15, "수식 쌓기", 3, Game.CALC, 0, Game.BUNDLE1),
            new Row(h, 16, "비밀 규칙 시세판", 8, Game.AUCTION, Game.DEDUCE, Game.BUNDLE1),
            new Row(h, 17, "잔디 조각 깔기", 8, Game.SPACE, 0, Game.BUNDLE1),
            new Row(h, 18, "짝 잇기", 2, Game.SPACE, 0, Game.BUNDLE1),
            new Row(h, 19, "숨은 낱말", 4, Game.DEDUCE, 0, Game.BUNDLE1),
            new Row(h, 20, "둘 중 하나", 16, Game.SENSE, 0, Game.BUNDLE1),
            new Row(h, 21, "두 마을 빵 나누기", 9, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 22, "컵 속 무늬", 2, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 23, "아홉 타일", 2, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 24, "아흔아홉 점", 2, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 25, "이마 카드", 2, Game.BET, 0, Game.BUNDLE2),
            new Row(h, 26, "이마 족보", 2, Game.BET, 0, Game.BUNDLE2),
            new Row(h, 27, "앞뒤 카드", 2, Game.BET, 0, Game.BUNDLE2),
            new Row(h, 28, "열 타일 내기", 2, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 29, "꼬마 장기", 2, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 30, "숫자 병정", 2, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 31, "빛줄기 거울", 2, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 32, "한 바퀴 철길", 2, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 33, "안 보이는 벽", 2, Game.MEMORY, 0, Game.BUNDLE2),
            new Row(h, 34, "셋 묶음 찾기", 2, Game.CALC, 0, Game.BUNDLE2),
            new Row(h, 35, "그림 짝 달리기", 2, Game.MEMORY, 0, Game.BUNDLE2),
            new Row(h, 36, "목표 수 만들기", 2, Game.MEMORY, 0, Game.BUNDLE2),
            new Row(h, 37, "모르는 기호", 2, Game.DEDUCE, 0, Game.BUNDLE2),
            new Row(h, 38, "열두 이름 외우기", 4, Game.MEMORY, 0, Game.BUNDLE2),
            new Row(h, 39, "네 색 네 수", 2, Game.DEDUCE, 0, Game.BUNDLE2),
            new Row(h, 40, "값 내리기 장터", 9, Game.AUCTION, 0, Game.BUNDLE2),
            new Row(h, 41, "같은 것 몇 명", 10, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 42, "별 모으기", 7, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 43, "큰손과 구두쇠", 6, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 44, "보석 나눠 먹기", 8, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 45, "구슬 아끼기", 6, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 46, "떠넘기기 경매", 6, Game.AUCTION, 0, Game.BUNDLE2),
            new Row(h, 47, "열 만들기 경매", 5, Game.AUCTION, 0, Game.BUNDLE2),
            new Row(h, 48, "덤 카드 내기", 7, Game.BET, 0, Game.BUNDLE2),
            new Row(h, 49, "주머니 캐기", 9, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 50, "열까 넘길까", 7, Game.CALC, 0, Game.BUNDLE2),
            new Row(h, 51, "몰래 응원 달리기", 10, Game.SENSE, 0, Game.BUNDLE2),
            new Row(h, 52, "가운데 등수 달리기", 10, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 53, "백 칸 오르기", 6, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 54, "양팔 대결", 10, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 55, "주사위 짜 맞추기", 7, Game.CALC, 0, Game.BUNDLE2),
            new Row(h, 56, "이어 이기기", 2, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 57, "가위바위보 내기", 2, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 58, "거짓말 자물쇠", 2, Game.DEDUCE, 0, Game.BUNDLE2),
            new Row(h, 59, "고르는 윷놀이", 4, Game.SPACE, 0, Game.BUNDLE2),
            new Row(h, 60, "못 믿을 윷놀이", 3, Game.BET, 0, Game.BUNDLE2),
            new Row(h, 61, "세 숫자 맞대결", 9, Game.PACT, 0, Game.BUNDLE2),
            new Row(h, 62, "몽땅 모으기", 8, Game.AUCTION, 0, Game.BUNDLE2),
            new Row(h, 63, "먼저 고르기 경매", 6, Game.AUCTION, 0, Game.BUNDLE2),
            new Row(h, 64, "색 맞춰 나누기", 8, Game.PACT, 0, Game.BUNDLE2),
            new Row(h, 65, "귀띔 시세판", 8, Game.AUCTION, 0, Game.BUNDLE2),
            new Row(h, 66, "단서 경주", 9, Game.DEDUCE, 0, Game.BUNDLE2),
            new Row(h, 67, "감기 옮기기", 10, Game.ROLE, 0, Game.BUNDLE2),
            new Row(h, 68, "두 마을 도둑", 8, Game.ROLE, 0, Game.BUNDLE2),
            new Row(h, 69, "숨은 편 재판", 10, Game.ROLE, 0, Game.BUNDLE2),
            new Row(h, 70, "숫자 탑과 방해꾼", 9, Game.ROLE, 0, Game.BUNDLE2),
            new Row(h, 71, "꽝 카드 돌리기", 10, Game.ROLE, 0, Game.BUNDLE2),
            new Row(h, 72, "먹고 먹히는 숲", 10, Game.ROLE, 0, Game.BUNDLE2),
            new Row(h, 73, "표 모으기", 10, Game.PACT, 0, Game.BUNDLE2),
            new Row(h, 74, "규칙 만들기 투표", 9, Game.PACT, 0, Game.BUNDLE2),
            new Row(h, 75, "적은 쪽 손가락", 10, Game.PACT, 0, Game.BUNDLE2),
            new Row(h, 76, "둥근 자리 줄 세우기", 10, Game.PACT, 0, Game.BUNDLE2),
            new Row(h, 77, "불 꺼진 사이", 10, Game.MIND, 0, Game.BUNDLE2),
            new Row(h, 78, "반반 가르기", 3, Game.DEDUCE, 0, Game.BUNDLE2),
            new Row(h, 79, "짝꿍 족보", 8, Game.BET, 0, Game.BUNDLE2),
            new Row(h, 80, "값 눈치 보기", 3, Game.AUCTION, 0, Game.BUNDLE2),
        };
    }

    /** The game of a code. The one place a game's class is named, so nothing else loads it. */
    static Game make(int id) {
        switch (id) {
            case 1: return new SevenBoxes();
            case 2: return new ThirteenScale();
            case 3: return new MemoryHands();
            case 4: return new SumRects();
            case 5: return new DudWheel();
            case 6: return new LimitCards();
            case 7: return new ShapeAuction();
            case 8: return new CoinJar();
            case 9: return new CardJanggi();
            case 10: return new FenceLand();
            case 11: return new BidOmok();
            case 12: return new EquationLights();
            case 13: return new BlockCount();
            case 14: return new GemSwap();
            case 15: return new FormulaTower();
            case 16: return new SecretTicker();
            case 17: return new TurfTiles();
            case 18: return new LinkPairs();
            case 19: return new HiddenWord();
            case 20: return new EitherOr();
            case 21: return new BreadVillages();
            case 22: return new CupMarks();
            case 23: return new NineTiles();
            case 24: return new NinetyNine();
            case 25: return new ForeheadCard();
            case 26: return new ForeheadHands();
            case 27: return new TwoFaceCards();
            case 28: return new TenTileBets();
            case 29: return new TinyJanggi();
            case 30: return new NumberTroops();
            case 31: return new BeamMirrors();
            case 32: return new LoopRail();
            case 33: return new UnseenWalls();
            case 34: return new TripleSets();
            case 35: return new PairRace();
            case 36: return new TargetNumber();
            case 37: return new UnknownSymbol();
            case 38: return new TwelveNames();
            case 39: return new FourColors();
            case 40: return new PriceMarket();
            case 41: return new SamePick();
            case 42: return new StarGather();
            case 43: return new SpenderMiser();
            case 44: return new GemShare();
            case 45: return new MarbleSave();
            case 46: return new PassAuction();
            case 47: return new TenAuction();
            case 48: return new BonusCards();
            case 49: return new PouchDig();
            case 50: return new OpenOrPass();
            case 51: return new CheerRace();
            case 52: return new MidRankRun();
            case 53: return new HundredClimb();
            case 54: return new TwoArmDuel();
            case 55: return new DiceHalves();
            case 56: return new LongRun();
            case 57: return new HandBets();
            case 58: return new LiarLock();
            case 59: return new PickYut();
            case 60: return new BluffYut();
            case 61: return new ThreeNumberDuels();
            case 62: return new CollectAll();
            case 63: return new FirstPickAuction();
            case 64: return new ColorShares();
            case 65: return new TipTicker();
            case 66: return new ClueRace();
            case 67: return new ColdSpread();
            case 68: return new VillageThief();
            case 69: return new HiddenSideTrial();
            case 70: return new NumberTower();
            case 71: return new DudCardPass();
            case 72: return new HungryForest();
            case 73: return new VoteGather();
            case 74: return new RuleVote();
            case 75: return new FewerFingers();
            case 76: return new RingLineup();
            case 77: return new DarkCrossing();
            case 78: return new HalfSplit();
            case 79: return new PairHands();
            case 80: return new PriceGuess();
            default: throw new IllegalArgumentException("no game " + id);
        }
    }

    /** Every game, made now: for the checks under ../test. The hub never calls this. */
    static Game[] all() {
        Row[] rows = rows(null);
        Game[] out = new Game[rows.length];
        for (int i = 0; i < out.length; i++) out[i] = make(rows[i].id());
        return out;
    }
}
