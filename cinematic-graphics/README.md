# Cinematic Graphics

A RuneLite plugin that draws ambient occlusion, bounced light, sun shadows, bloom, distance haze, sharpening and color
grading over the 3D scene. The interface isn't touched.

It doesn't replace the renderer. It draws over each frame that one of these has finished:

- **GPU plugin** (built in): works as is.
- **117 HD**: needs `117hd-scene-rendered.patch`, a small change that makes 117 HD announce each finished scene. 117 HD
  draws and shows a frame in one step, so nothing can be added in between without it. `run-with-117hd.sh` downloads
  117 HD, applies the patch and starts both. Sun shadows are left to 117 HD, and its legacy renderer isn't supported.

It needs OpenGL 4.5, so it doesn't work on macOS.

## Run

You need JDK 17 or 21.

```sh
../gradlew -p . run      # with the GPU plugin
./run-with-117hd.sh      # with 117 HD
```

Turn on "Cinematic Graphics", and either "GPU" or "117 HD", in the plugin list. This starts the latest released RuneLite
client, not the fork that this directory is in. To log in with a Jagex account, see
[Using Jagex Accounts](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).

"Show GPU time" in the settings shows what the effects cost on your graphics card.

## Game rules

The plugin only changes the color of pixels that are already drawn. It reads the camera, the viewport and whether you
are underground, and it sends no input and shows no information that the game hides.

Jagex approves RuneLite as a client and has no published rule about graphics plugins that we found. It also doesn't say
whether running a plugin from source is covered. The settled route is to have RuneLite review the plugin for the Plugin
Hub.

## Limits

The effects only know what is on screen. A tree outside of the view casts no shadow, and shadows can fade near the edges.

## Test

`../gradlew -p . test` needs a display and OpenGL 4.5. Tests that draw are skipped without them.
