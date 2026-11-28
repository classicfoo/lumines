# Lumines project guidance

## Game constraints

- Keep the game native Android Kotlin and landscape-only.
- Use touch gestures for play. There is no soft-drop action.
- Keep the two-color 2×2 block gameplay and the alternating cyan/pink four-block logo.
- Do not add music or sound unless the user asks.

## Game skills

The project-local skill copies live in `.agents/skills/`. Read the relevant guide before changing:

- Touch controls: `.agents/skills/input-systems/SKILL.md`
- Board rules and matching: `.agents/skills/puzzle/SKILL.md`, plus `references/board-and-resolution.md`
- Game feel and feedback: `.agents/skills/game-feel/SKILL.md`
- HUD, layout, and menus: `.agents/skills/game-ui-ux/SKILL.md`
- Sound effects and volume controls: `.agents/skills/audio-design/SKILL.md`
- Visual assets and style consistency: `.agents/skills/create-game-assets/SKILL.md`

These selected cross-engine guides were copied from the upstream `gamedev-skills/awesome-gamedev-agent-skills` collection. Source commit and license are recorded in `.agents/skills/UPSTREAM.md`.
