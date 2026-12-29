# DH OptiFine Shader Compat

A client-side Forge mod for Minecraft 1.12.2. It lets OptiFine shader packs render
[Distant Horizons](https://gitlab.com/distant-horizons-team/distant-horizons) LODs.

Without it, Distant Horizons only supports shaders through Iris, which doesn't exist for 1.12.2.
This mod fills that gap for OptiFine.

**NOTE:** this mod is primarily made with my custom version of [MakeUpUltraFast](https://github.com/Zockerpack/MakeUpUltraFast) shader in mind. For any other shader YMMV (as in: it will probably not work).

PRs for other shaders are welcome, but it **must not** break compatibility with my own.

## Showcase

![Desert and savanna with Distant Horizons LODs and an OptiFine shader pack](images/screenshot-desert.png)

![Plains and ocean with Distant Horizons LODs and an OptiFine shader pack](images/screenshot-plains.png)

## What it does

- Tells Distant Horizons that a shader mod is active, so it switches to its shader render path
  (the same one it uses with Iris).
- Loads the `dh_terrain`, `dh_water` and `dh_shadow` programs from the shader pack and renders
  the LODs through them. The pack's vertex shaders are patched so they can read DH's vertex
  format.
- Gives the shader pack the DH textures and uniforms it expects: `dhDepthTex`,
  `dhNearPlane`, `dhFarPlane`, `dhRenderDistance`, `dhProjection`, `dhProjectionInverse`
  and `dhPreviousProjection`.
- Renders LODs into the shadow map, so shadows also show up in the distance.

You need a shader pack that supports Distant Horizons, i.e. one that ships `dh_terrain` / `dh_water`
programs (most packs made for Iris + DH do).

If OptiFine or Distant Horizons is missing, the mod does nothing.

## ⚠️ Compatibility

This mod hooks deep into OptiFine and Distant Horizons internals, so it **only works with these
exact versions**:

| Mod | Version |
|---|---|
| Minecraft | 1.12.2 Forge |
| OptiFine | `OptiFine_1.12.2_HD_U_G6_pre1` |
| Distant Horizons | `3.4.1`, `3.5.0` |
| MixinBooter | 12.7 or newer |
| Shader | [MakeUpUltraFast](https://github.com/Zockerpack/MakeUpUltraFast) |

Any other version of OptiFine or Distant Horizons will most likely crash or not render
correctly.

## Building

Put `DistantHorizons-3.4.1-1.12.2-forge.jar` into the `libs/` folder, then run:

```sh
./gradlew build
```

The jar ends up in `build/libs/`.

## Credits

- The Distant Horizons team
- The Iris / Angelica DH integration, used as the reference design
