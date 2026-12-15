# Pyrite attribution

Pyrite is licensed under the MIT License except for the Apache-licensed motion code below.

## Android Code

Copyright 2005-2008 The Android Open Source Project

This product includes software developed as part of
The Android Open Source Project (http://source.android.com).

Copyright (C) 2022, 2024 The Android Open Source Project.
BackMotion.kt and ScreenBackCallback.kt adapt Android 17.0.0 r2 (frameworks/base
008444ab4b0b846a884dcbe6de97d8d5cd4e7451) under the Apache License, Version 2.0.
Pyrite replaces Shell surfaces, progress delivery and dynamic animation with
Compose layers, public callbacks and a closed-form spring. See LICENSE-AOSP.txt
under pyrite/src/main/resources/META-INF/pyrite (META-INF/pyrite in classes.jar).

## MIT components

The UI patterns and component structure were researched and ported in the following repositories, all carrying MIT License / Copyright (c) 2026 Azul1nk:

- Glyph Barty, glyphvisualizer, reference HEAD 53e568c:
  SettingsListComponents.kt, SettingsScreen.kt, AboutScreen.kt, ui/theme,
  VisualizerControls.kt (ParameterSlider), VisualizerApp.kt (screen_transition).
- Glyph Barty, glyphvisualizer, reference HEAD 2051e3b:
  VersionDetailsDialog.kt and the dialog's English and Japanese strings.
- NITTC Scheduler, schedulernittc, reference HEAD 26913ba plus existing uncommitted settings UI changes:
  ui/components/AppSettingsComponents.kt, AppComponents.kt, AboutOverviewMosaic.kt.
- ShutUp, shutup, reference HEAD 34241e9:
  SettingsComponents.kt, AboutOverview.kt, AboutScreen.kt, Theme.kt, Type.kt,
  ShutterApp.kt (ScreenScaffold, screen_transition), res/drawable/ic_arrow_back.xml.

Source-derived themes, settings row geometry, About bridge drawing and test-only reference fixtures retain the original MIT attribution. Pyrite reorganizes these shared patterns into host-controlled APIs and uses Google-provided Material 3 APIs for standard Material components. App integrations remain in the consuming repositories and are not bundled in the library.

Nothing-owned Ndot/NType font files are NOT included. Their embedded license terms are not treated as MIT. Pyrite uses standard system fonts by default; hosts may supply their own FontFamily values. Nothing is referenced only as a visual inspiration; no official affiliation is claimed.

App-specific logos, Glyph SDK binaries, Shizuku/Hidden API integrations, app update/download logic, and Markwon are not bundled in Pyrite.

AndroidX Compose and Material 3 are third-party dependencies under their respective licenses (primarily Apache License 2.0). They are referenced through Maven, not vendored source.
