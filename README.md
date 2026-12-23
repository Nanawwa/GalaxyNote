# GalaxyNote

GalaxyNote is an open source Android tablet whiteboard and handwritten notebook.
It is designed for stylus input, pressure sensitive strokes, paper templates, layered pages, PDF annotation, image insertion and portable notebook files.

The project is an independent implementation inspired by the interaction patterns observed in the supplied StarNote APK. It does not include StarNote code, assets or branding.

## Current features

- Notebook library with favorites, trash, search, folders and tags
- Stylus aware fountain pen, ballpoint, marker, pencil and brush strokes
- Pressure sensitive rendering and palm rejection mode
- Full and partial erasing
- Lasso and rectangle selection with move and duplicate actions
- Lines, arrows, rectangles, ovals, triangles and tables
- Dot, ruled, grid, Cornell, music, isometric and daily planning paper
- Multiple pages and layers
- Image and multi page PDF import
- Foreground microphone recording with playback and M4A export
- PNG, PDF and `.galaxynote` archive export
- Offline first storage with atomic saves

## Cloud build only

This repository intentionally does not include a Gradle wrapper or a local build script.
The supported build entry point is GitHub Actions.

Push a commit or run **Android cloud build** from the Actions tab. The workflow installs the Android SDK on a GitHub hosted runner, builds the debug APK and uploads it as `GalaxyNote-debug`.

The APK is not stored in Git and local Android emulators are not required.

## License

Apache License 2.0. See [LICENSE](LICENSE).
