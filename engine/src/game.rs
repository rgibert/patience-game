//! Klondike solitaire rules.
//!
//! Pile indices used throughout the engine (and across the JNI boundary):
//!
//! | index  | pile              |
//! |--------|-------------------|
//! | 0      | stock             |
//! | 1      | waste             |
//! | 2..=5  | foundations (4)   |
//! | 6..=12 | tableau (7)       |

use serde::{Deserialize, Serialize};

pub const STOCK: usize = 0;
pub const WASTE: usize = 1;
pub const FOUNDATION_START: usize = 2;
pub const TABLEAU_START: usize = 6;
pub const PILE_COUNT: usize = 13;

/// Maximum number of undo snapshots kept (and saved).
pub const MAX_HISTORY: usize = 500;

pub mod scoring {
    pub const WASTE_TO_TABLEAU: i32 = 5;
    pub const TO_FOUNDATION: i32 = 10;
    pub const TURN_OVER: i32 = 5;
    pub const FOUNDATION_TO_TABLEAU: i32 = -15;
    pub const RECYCLE_DRAW_ONE: i32 = -100;
    pub const RECYCLE_DRAW_THREE: i32 = -20;
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub struct Card {
    /// 0 = clubs, 1 = diamonds, 2 = hearts, 3 = spades.
    #[serde(rename = "s")]
    pub suit: u8,
    /// 1 = ace ... 13 = king.
    #[serde(rename = "r")]
    pub rank: u8,
    #[serde(rename = "u")]
    pub face_up: bool,
}

impl Card {
    pub fn new(suit: u8, rank: u8, face_up: bool) -> Self {
        Card {
            suit,
            rank,
            face_up,
        }
    }

    pub fn is_red(&self) -> bool {
        self.suit == 1 || self.suit == 2
    }

    /// Unique id 0..52, stable for the card's whole life (used by the UI as an animation key).
    pub fn id(&self) -> u8 {
        self.suit * 13 + self.rank - 1
    }
}

/// A move from `from` (starting at card `index` in that pile) onto pile `to`.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub struct Move {
    pub from: usize,
    pub index: usize,
    pub to: usize,
}

/// Result of asking for a hint.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Hint {
    Move(Move),
    Draw,
    None,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
struct Snapshot {
    piles: Vec<Vec<Card>>,
    score: i32,
    moves: u32,
    recycles: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Game {
    pub seed: u64,
    pub draw_count: u8,
    pub piles: Vec<Vec<Card>>,
    pub score: i32,
    pub moves: u32,
    pub recycles: u32,
    #[serde(default)]
    history: Vec<Snapshot>,
}

/// Small deterministic PRNG (SplitMix64) so a seed always produces the same deal on every platform.
struct SplitMix64(u64);

impl SplitMix64 {
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z ^ (z >> 31)
    }

    fn below(&mut self, n: u64) -> u64 {
        // Rejection sampling for an unbiased result.
        let zone = u64::MAX - (u64::MAX % n);
        loop {
            let v = self.next();
            if v < zone {
                return v % n;
            }
        }
    }
}

pub fn is_foundation(pile: usize) -> bool {
    (FOUNDATION_START..TABLEAU_START).contains(&pile)
}

pub fn is_tableau(pile: usize) -> bool {
    (TABLEAU_START..PILE_COUNT).contains(&pile)
}

impl Game {
    pub fn new(seed: u64, draw_count: u8) -> Self {
        let draw_count = if draw_count == 3 { 3 } else { 1 };
        let mut deck: Vec<Card> = (0..4u8)
            .flat_map(|s| (1..=13u8).map(move |r| Card::new(s, r, false)))
            .collect();
        let mut rng = SplitMix64(seed);
        for i in (1..deck.len()).rev() {
            let j = rng.below(i as u64 + 1) as usize;
            deck.swap(i, j);
        }

        let mut piles: Vec<Vec<Card>> = vec![Vec::new(); PILE_COUNT];
        for col in 0..7 {
            for row in 0..=col {
                let mut card = deck.pop().expect("deck has 52 cards");
                card.face_up = row == col;
                piles[TABLEAU_START + col].push(card);
            }
        }
        // Remaining 24 cards form the stock, face down; the last element is the top.
        piles[STOCK] = deck;

        Game {
            seed,
            draw_count,
            piles,
            score: 0,
            moves: 0,
            recycles: 0,
            history: Vec::new(),
        }
    }

    /// Build a game from explicit piles (mainly for tests).
    pub fn from_piles(piles: Vec<Vec<Card>>, draw_count: u8) -> Self {
        assert_eq!(piles.len(), PILE_COUNT);
        Game {
            seed: 0,
            draw_count,
            piles,
            score: 0,
            moves: 0,
            recycles: 0,
            history: Vec::new(),
        }
    }

    pub fn can_undo(&self) -> bool {
        !self.history.is_empty()
    }

    pub fn is_won(&self) -> bool {
        (FOUNDATION_START..TABLEAU_START).all(|f| self.piles[f].len() == 13)
    }

    /// True when every remaining card is visible, so the game can be finished automatically.
    pub fn can_auto_complete(&self) -> bool {
        !self.is_won()
            && self.piles[STOCK].is_empty()
            && self.piles[WASTE].is_empty()
            && (TABLEAU_START..PILE_COUNT).all(|t| self.piles[t].iter().all(|c| c.face_up))
    }

    fn snapshot(&mut self) {
        self.history.push(Snapshot {
            piles: self.piles.clone(),
            score: self.score,
            moves: self.moves,
            recycles: self.recycles,
        });
        if self.history.len() > MAX_HISTORY {
            let excess = self.history.len() - MAX_HISTORY;
            self.history.drain(0..excess);
        }
    }

    pub fn undo(&mut self) -> bool {
        match self.history.pop() {
            Some(s) => {
                self.piles = s.piles;
                self.score = s.score;
                self.moves = s.moves;
                self.recycles = s.recycles;
                true
            }
            None => false,
        }
    }

    fn add_score(&mut self, delta: i32) {
        self.score = (self.score + delta).max(0);
    }

    /// Tap on the stock: deal to the waste, or recycle the waste when the stock is empty.
    pub fn draw(&mut self) -> bool {
        if self.piles[STOCK].is_empty() && self.piles[WASTE].is_empty() {
            return false;
        }
        self.snapshot();
        if self.piles[STOCK].is_empty() {
            let mut waste = std::mem::take(&mut self.piles[WASTE]);
            waste.reverse();
            for c in waste.iter_mut() {
                c.face_up = false;
            }
            self.piles[STOCK] = waste;
            self.recycles += 1;
            let penalty = if self.draw_count == 1 {
                scoring::RECYCLE_DRAW_ONE
            } else {
                scoring::RECYCLE_DRAW_THREE
            };
            self.add_score(penalty);
        } else {
            for _ in 0..self.draw_count {
                match self.piles[STOCK].pop() {
                    Some(mut c) => {
                        c.face_up = true;
                        self.piles[WASTE].push(c);
                    }
                    None => break,
                }
            }
        }
        self.moves += 1;
        true
    }

    /// Whether the cards from `from[index..]` may legally be placed on `to`.
    pub fn is_valid_move(&self, m: Move) -> bool {
        let Move { from, index, to } = m;
        if from >= PILE_COUNT || to >= PILE_COUNT || from == to {
            return false;
        }
        let src = &self.piles[from];
        if index >= src.len() {
            return false;
        }
        let moving = &src[index..];
        if !moving[0].face_up {
            return false;
        }
        // Only the top card may leave the waste or a foundation.
        if (from == WASTE || is_foundation(from)) && moving.len() != 1 {
            return false;
        }
        if from == STOCK {
            return false;
        }
        // A moved tableau run must be a valid alternating descending sequence.
        if moving.windows(2).any(|w| {
            !(w[1].face_up && w[0].is_red() != w[1].is_red() && w[0].rank == w[1].rank + 1)
        }) {
            return false;
        }

        let card = moving[0];
        let dst = &self.piles[to];
        if is_foundation(to) {
            if moving.len() != 1 {
                return false;
            }
            match dst.last() {
                None => card.rank == 1,
                Some(top) => top.suit == card.suit && top.rank + 1 == card.rank,
            }
        } else if is_tableau(to) {
            match dst.last() {
                None => card.rank == 13,
                Some(top) => {
                    top.face_up && top.is_red() != card.is_red() && top.rank == card.rank + 1
                }
            }
        } else {
            false
        }
    }

    /// Perform a move if legal. Returns false (and changes nothing) otherwise.
    pub fn apply_move(&mut self, m: Move) -> bool {
        if !self.is_valid_move(m) {
            return false;
        }
        self.snapshot();
        let moving = self.piles[m.from].split_off(m.index);
        self.piles[m.to].extend(moving);

        let delta = match (m.from, m.to) {
            (WASTE, t) if is_tableau(t) => scoring::WASTE_TO_TABLEAU,
            (f, t) if !is_foundation(f) && is_foundation(t) => scoring::TO_FOUNDATION,
            (f, t) if is_foundation(f) && is_tableau(t) => scoring::FOUNDATION_TO_TABLEAU,
            _ => 0,
        };
        self.add_score(delta);

        if is_tableau(m.from) {
            if let Some(top) = self.piles[m.from].last_mut() {
                if !top.face_up {
                    top.face_up = true;
                    self.score += scoring::TURN_OVER;
                }
            }
        }
        self.moves += 1;
        true
    }

    /// Choose the best destination for the cards at `from[index..]` (used for tap-to-move).
    pub fn best_destination(&self, from: usize, index: usize) -> Option<usize> {
        let len = self.piles.get(from)?.len();
        if index >= len {
            return None;
        }
        // Single cards go to the foundation first.
        if index + 1 == len && !is_foundation(from) {
            // Prefer a foundation that already holds this suit, then an empty one.
            let mut empties = None;
            for f in FOUNDATION_START..TABLEAU_START {
                let m = Move { from, index, to: f };
                if self.is_valid_move(m) {
                    if self.piles[f].is_empty() {
                        empties.get_or_insert(f);
                    } else {
                        return Some(f);
                    }
                }
            }
            if empties.is_some() {
                return empties;
            }
        }
        // Then a non-empty tableau column, then an empty one (but never shuffle a king
        // that's already at the bottom of a column into another empty column).
        let mut empty_target = None;
        for t in TABLEAU_START..PILE_COUNT {
            let m = Move { from, index, to: t };
            if !self.is_valid_move(m) {
                continue;
            }
            if self.piles[t].is_empty() {
                if !(is_tableau(from) && index == 0) {
                    empty_target.get_or_insert(t);
                }
            } else {
                return Some(t);
            }
        }
        empty_target
    }

    /// Tap-to-move: move the cards to the best destination, if there is one.
    pub fn auto_move(&mut self, from: usize, index: usize) -> bool {
        match self.best_destination(from, index) {
            Some(to) => self.apply_move(Move { from, index, to }),
            None => false,
        }
    }

    /// Move one card to a foundation, lowest rank first. Returns false when nothing could move.
    pub fn auto_complete_step(&mut self) -> bool {
        let mut best: Option<(u8, usize)> = None;
        for from in std::iter::once(WASTE).chain(TABLEAU_START..PILE_COUNT) {
            if let Some(card) = self.piles[from].last() {
                let idx = self.piles[from].len() - 1;
                if self.foundation_for(from, idx).is_some()
                    && best.is_none_or(|(r, _)| card.rank < r)
                {
                    best = Some((card.rank, from));
                }
            }
        }
        match best {
            Some((_, from)) => {
                let idx = self.piles[from].len() - 1;
                let to = self.foundation_for(from, idx).expect("checked above");
                self.apply_move(Move {
                    from,
                    index: idx,
                    to,
                })
            }
            None => {
                // Nothing playable to a foundation: deal from the stock if possible.
                if !self.piles[STOCK].is_empty() || !self.piles[WASTE].is_empty() {
                    self.draw()
                } else {
                    false
                }
            }
        }
    }

    fn foundation_for(&self, from: usize, index: usize) -> Option<usize> {
        (FOUNDATION_START..TABLEAU_START).find(|&f| self.is_valid_move(Move { from, index, to: f }))
    }

    /// Suggest a useful move. Moves to the foundation come first, then moves that reveal a
    /// face-down card, then other productive moves, then drawing from the stock.
    pub fn hint(&self) -> Hint {
        // 1. Anything to a foundation.
        for from in std::iter::once(WASTE).chain(TABLEAU_START..PILE_COUNT) {
            let len = self.piles[from].len();
            if len > 0 {
                if let Some(to) = self.foundation_for(from, len - 1) {
                    return Hint::Move(Move {
                        from,
                        index: len - 1,
                        to,
                    });
                }
            }
        }
        // 2. Tableau runs whose move reveals a face-down card or frees a column for a king.
        for from in TABLEAU_START..PILE_COUNT {
            let pile = &self.piles[from];
            let Some(first_up) = pile.iter().position(|c| c.face_up) else {
                continue;
            };
            if first_up == 0 {
                // Moving a whole column only helps if it isn't a king going to another empty column.
                for to in TABLEAU_START..PILE_COUNT {
                    if !self.piles[to].is_empty() && self.is_valid_move(Move { from, index: 0, to })
                    {
                        return Hint::Move(Move { from, index: 0, to });
                    }
                }
                continue;
            }
            for to in TABLEAU_START..PILE_COUNT {
                let m = Move {
                    from,
                    index: first_up,
                    to,
                };
                if self.is_valid_move(m) {
                    return Hint::Move(m);
                }
            }
        }
        // 3. Waste card onto the tableau.
        let wl = self.piles[WASTE].len();
        if wl > 0 {
            for to in TABLEAU_START..PILE_COUNT {
                let m = Move {
                    from: WASTE,
                    index: wl - 1,
                    to,
                };
                if self.is_valid_move(m) {
                    return Hint::Move(m);
                }
            }
        }
        // 4. Draw.
        if !self.piles[STOCK].is_empty() || !self.piles[WASTE].is_empty() {
            return Hint::Draw;
        }
        Hint::None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn empty_piles() -> Vec<Vec<Card>> {
        vec![Vec::new(); PILE_COUNT]
    }

    fn up(s: u8, r: u8) -> Card {
        Card::new(s, r, true)
    }

    fn down(s: u8, r: u8) -> Card {
        Card::new(s, r, false)
    }

    #[test]
    fn deal_layout_is_correct() {
        let g = Game::new(42, 1);
        assert_eq!(g.piles[STOCK].len(), 24);
        assert!(g.piles[WASTE].is_empty());
        for col in 0..7 {
            let p = &g.piles[TABLEAU_START + col];
            assert_eq!(p.len(), col + 1);
            assert!(p.last().unwrap().face_up);
            assert!(p[..col].iter().all(|c| !c.face_up));
        }
        let mut ids: Vec<u8> = g.piles.iter().flatten().map(|c| c.id()).collect();
        ids.sort();
        assert_eq!(ids, (0..52).collect::<Vec<u8>>());
    }

    #[test]
    fn deals_are_deterministic_and_vary_by_seed() {
        assert_eq!(Game::new(7, 1).piles, Game::new(7, 1).piles);
        assert_ne!(Game::new(7, 1).piles, Game::new(8, 1).piles);
    }

    #[test]
    fn draw_one_and_recycle() {
        let mut g = Game::new(1, 1);
        for _ in 0..24 {
            assert!(g.draw());
        }
        assert!(g.piles[STOCK].is_empty());
        assert_eq!(g.piles[WASTE].len(), 24);
        let first_drawn = g.piles[WASTE][0];
        assert!(g.draw()); // recycle
        assert_eq!(g.piles[STOCK].len(), 24);
        assert!(g.piles[WASTE].is_empty());
        assert_eq!(g.recycles, 1);
        // The first card drawn is drawn first again.
        assert!(g.draw());
        assert_eq!(g.piles[WASTE][0].id(), first_drawn.id());
    }

    #[test]
    fn draw_three() {
        let mut g = Game::new(1, 3);
        assert!(g.draw());
        assert_eq!(g.piles[WASTE].len(), 3);
        assert_eq!(g.piles[STOCK].len(), 21);
        assert!(g.piles[WASTE].iter().all(|c| c.face_up));
    }

    #[test]
    fn foundation_rules() {
        let mut p = empty_piles();
        p[WASTE] = vec![up(2, 2)];
        p[TABLEAU_START] = vec![up(2, 1)];
        let mut g = Game::from_piles(p, 1);
        // Two of hearts cannot go to an empty foundation.
        assert!(!g.is_valid_move(Move {
            from: WASTE,
            index: 0,
            to: 2
        }));
        assert!(g.apply_move(Move {
            from: TABLEAU_START,
            index: 0,
            to: 2
        }));
        assert!(g.apply_move(Move {
            from: WASTE,
            index: 0,
            to: 2
        }));
        assert_eq!(g.piles[2].len(), 2);
        assert_eq!(g.score, 20);
    }

    #[test]
    fn tableau_rules_and_turn_over() {
        let mut p = empty_piles();
        p[TABLEAU_START] = vec![down(0, 5), up(2, 9)]; // 9 hearts
        p[TABLEAU_START + 1] = vec![up(3, 10)]; // 10 spades
        p[TABLEAU_START + 2] = vec![up(1, 10)]; // 10 diamonds
        let mut g = Game::from_piles(p, 1);
        // Red on red is illegal.
        assert!(!g.is_valid_move(Move {
            from: TABLEAU_START,
            index: 1,
            to: TABLEAU_START + 2
        }));
        assert!(g.apply_move(Move {
            from: TABLEAU_START,
            index: 1,
            to: TABLEAU_START + 1
        }));
        assert!(
            g.piles[TABLEAU_START][0].face_up,
            "card underneath is turned over"
        );
        assert_eq!(g.score, scoring::TURN_OVER);
    }

    #[test]
    fn only_kings_on_empty_columns_and_runs_move_together() {
        let mut p = empty_piles();
        p[TABLEAU_START] = vec![down(0, 1), up(3, 13), up(2, 12), up(0, 11)];
        p[TABLEAU_START + 1] = vec![up(2, 5)];
        let mut g = Game::from_piles(p, 1);
        assert!(!g.is_valid_move(Move {
            from: TABLEAU_START + 1,
            index: 0,
            to: TABLEAU_START + 2
        }));
        assert!(g.apply_move(Move {
            from: TABLEAU_START,
            index: 1,
            to: TABLEAU_START + 2
        }));
        assert_eq!(g.piles[TABLEAU_START + 2].len(), 3);
        assert_eq!(g.piles[TABLEAU_START].len(), 1);
        assert!(g.piles[TABLEAU_START][0].face_up);
    }

    #[test]
    fn cannot_move_face_down_or_broken_runs() {
        let mut p = empty_piles();
        p[TABLEAU_START] = vec![down(3, 13), up(2, 12)];
        p[TABLEAU_START + 1] = vec![up(3, 13), up(2, 12), up(1, 11)]; // red on red: broken
        let g = Game::from_piles(p, 1);
        assert!(!g.is_valid_move(Move {
            from: TABLEAU_START,
            index: 0,
            to: TABLEAU_START + 2
        }));
        assert!(!g.is_valid_move(Move {
            from: TABLEAU_START + 1,
            index: 1,
            to: TABLEAU_START + 2
        }));
    }

    #[test]
    fn undo_restores_state() {
        let mut g = Game::new(99, 1);
        let before = g.clone();
        assert!(g.draw());
        assert!(g.can_undo());
        assert!(g.undo());
        assert_eq!(g.piles, before.piles);
        assert_eq!(g.moves, 0);
        assert!(!g.undo());
    }

    #[test]
    fn auto_move_prefers_foundation() {
        let mut p = empty_piles();
        p[WASTE] = vec![up(0, 1)];
        p[TABLEAU_START] = vec![up(2, 2)];
        let mut g = Game::from_piles(p, 1);
        assert!(g.auto_move(WASTE, 0));
        assert!(is_foundation(
            (FOUNDATION_START..TABLEAU_START)
                .find(|&f| !g.piles[f].is_empty())
                .unwrap()
        ));
    }

    #[test]
    fn auto_move_does_not_shuffle_bottom_king() {
        let mut p = empty_piles();
        p[TABLEAU_START] = vec![up(3, 13)];
        let g = Game::from_piles(p, 1);
        assert_eq!(g.best_destination(TABLEAU_START, 0), None);
    }

    #[test]
    fn auto_complete_wins() {
        let mut p = empty_piles();
        // Every card face up spread over the tableau in descending runs per suit.
        for s in 0..4u8 {
            p[TABLEAU_START + s as usize] = (1..=13u8).rev().map(|r| up(s, r)).collect();
        }
        let mut g = Game::from_piles(p, 1);
        assert!(g.can_auto_complete());
        let mut steps = 0;
        while g.auto_complete_step() {
            steps += 1;
            assert!(steps <= 52);
        }
        assert!(g.is_won());
        assert_eq!(steps, 52);
        assert!(!g.can_auto_complete());
    }

    #[test]
    fn hint_finds_foundation_then_draw() {
        let mut p = empty_piles();
        p[TABLEAU_START] = vec![up(1, 1)];
        p[STOCK] = vec![down(0, 5)];
        let g = Game::from_piles(p, 1);
        assert_eq!(
            g.hint(),
            Hint::Move(Move {
                from: TABLEAU_START,
                index: 0,
                to: 2
            })
        );

        let mut p = empty_piles();
        p[STOCK] = vec![down(0, 5)];
        p[TABLEAU_START] = vec![up(1, 9)];
        assert_eq!(Game::from_piles(p, 1).hint(), Hint::Draw);
    }

    #[test]
    fn serde_round_trip_keeps_history() {
        let mut g = Game::new(5, 3);
        g.draw();
        g.draw();
        let json = serde_json::to_string(&g).unwrap();
        let mut back: Game = serde_json::from_str(&json).unwrap();
        assert_eq!(back, g);
        assert!(back.undo());
    }

    #[test]
    fn history_is_capped() {
        let mut g = Game::new(3, 1);
        for _ in 0..(MAX_HISTORY + 50) {
            g.draw();
        }
        assert_eq!(g.history.len(), MAX_HISTORY);
    }

    #[test]
    fn random_play_never_breaks_invariants() {
        // Play many games by repeatedly following hints and check the deck stays intact.
        for seed in 0..200u64 {
            let mut g = Game::new(seed, if seed % 2 == 0 { 1 } else { 3 });
            for _ in 0..400 {
                match g.hint() {
                    Hint::Move(m) => assert!(g.apply_move(m)),
                    Hint::Draw => assert!(g.draw()),
                    Hint::None => break,
                }
                let total: usize = g.piles.iter().map(|p| p.len()).sum();
                assert_eq!(total, 52);
                for pile in &g.piles[FOUNDATION_START..TABLEAU_START] {
                    for (i, c) in pile.iter().enumerate() {
                        assert_eq!(c.rank as usize, i + 1);
                        assert_eq!(c.suit, pile[0].suit);
                    }
                }
                if g.is_won() {
                    break;
                }
            }
        }
    }
}
