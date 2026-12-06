/*
 * 두뇌 서바이벌 — Copyright (c) 2026 otterpebble. MIT License (see ../LICENSE).
 * The games of the collection, in the order the list shows them. A new game is one file
 * under games/ and one line here (../README.md).
 */

final class Games {
    static Game[] all() {
        return new Game[] {
            new SevenBoxes(),
            new ThirteenScale(),
            new MemoryHands(),
            new SumRects(),
            new DudWheel(),
            new LimitCards(),
            new ShapeAuction(),
            new CoinJar(),
            new CardJanggi(),
            new FenceLand(),
            new BidOmok(),
            new EquationLights(),
            new BlockCount(),
            new GemSwap(),
            new FormulaTower(),
            new SecretTicker(),
            new TurfTiles(),
            new LinkPairs(),
            new HiddenWord(),
            new EitherOr(),
        };
    }
}
