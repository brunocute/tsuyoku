# Gemma pack (AI coach)

Google Play downloads this pack on demand, only on phones without Gemini Nano, when the user
taps "Download the AI coach" (Settings > AI coach, or the Trainer).

Before building a release bundle (`./gradlew :app:bundleRelease`):

1. Sign in to Hugging Face, accept the Gemma licence, and download Gemma 3 1B IT as an int4
   `.task` file for MediaPipe: `Gemma3-1B-IT_multi-prefill-seq_q4_block128_ekv1280.task` (689 MB) from huggingface.co/litert-community/Gemma3-1B-IT.
2. Save it as `gemma_pack/src/main/assets/gemma/model.task` (git ignores it).
3. Keep `NOTICE.txt` next to it (the Gemma Terms of Use notice).

Testing: plain APK installs (USB) don't include asset packs. Debug builds keep an
"Import Gemma file" button instead; to test the real Play download, upload the bundle to the
Play Console internal testing track.
