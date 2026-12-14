//! Plain-Rust facade over [`Game`] used by the JNI bridge. Everything that crosses the
//! boundary is either a primitive or a JSON string, which keeps the bridge tiny.

use crate::game::{Card, Game, Hint, Move};
use serde::Serialize;

/// What the UI needs to render one frame. Undo history is deliberately omitted.
#[derive(Serialize)]
pub struct View<'a> {
    pub seed: u64,
    pub draw_count: u8,
    pub score: i32,
    pub moves: u32,
    pub won: bool,
    pub can_undo: bool,
    pub can_auto_complete: bool,
    pub piles: &'a [Vec<Card>],
}

pub fn view_json(g: &Game) -> String {
    serde_json::to_string(&View {
        seed: g.seed,
        draw_count: g.draw_count,
        score: g.score,
        moves: g.moves,
        won: g.is_won(),
        can_undo: g.can_undo(),
        can_auto_complete: g.can_auto_complete(),
        piles: &g.piles,
    })
    .expect("view serialises")
}

pub fn save_json(g: &Game) -> String {
    serde_json::to_string(g).expect("game serialises")
}

pub fn load_json(json: &str) -> Option<Game> {
    let g: Game = serde_json::from_str(json).ok()?;
    // Reject corrupt saves rather than crash later.
    if g.piles.len() != crate::game::PILE_COUNT {
        return None;
    }
    if g.piles
        .iter()
        .flatten()
        .any(|c| c.suit > 3 || !(1..=13).contains(&c.rank))
    {
        return None;
    }
    let mut ids: Vec<u8> = g.piles.iter().flatten().map(|c| c.id()).collect();
    ids.sort_unstable();
    if ids != (0..52).collect::<Vec<u8>>() {
        return None;
    }
    Some(g)
}

pub fn hint_json(g: &Game) -> String {
    match g.hint() {
        Hint::Move(Move { from, index, to }) => {
            format!(r#"{{"type":"move","from":{from},"index":{index},"to":{to}}}"#)
        }
        Hint::Draw => r#"{"type":"draw"}"#.to_string(),
        Hint::None => r#"{"type":"none"}"#.to_string(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn view_has_expected_fields() {
        let g = Game::new(1, 1);
        let v: serde_json::Value = serde_json::from_str(&view_json(&g)).unwrap();
        assert_eq!(v["piles"].as_array().unwrap().len(), 13);
        assert_eq!(v["won"], false);
        assert_eq!(v["piles"][6][0]["u"], true);
    }

    #[test]
    fn load_rejects_garbage() {
        assert!(load_json("{}").is_none());
        assert!(load_json("not json").is_none());
        let g = Game::new(3, 1);
        assert_eq!(load_json(&save_json(&g)), Some(g));
    }

    #[test]
    fn hint_json_shapes() {
        let g = Game::new(10, 1);
        let v: serde_json::Value = serde_json::from_str(&hint_json(&g)).unwrap();
        assert!(["move", "draw"].contains(&v["type"].as_str().unwrap()));
    }
}
