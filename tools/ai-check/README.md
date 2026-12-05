# ai-check (Part 3)

Runs both on-phone models on this computer with LiteRT-LM's JVM library and the app's own reply
rules, over the 50 mock prompts that `LocalAiTest` writes to `app/build/mock_prompts.tsv`.
Not part of the app; no keys, nothing uploaded. Desktop speed is not phone speed.

    ./gradlew.bat :app:testDebugUnitTest --tests com.tsuyoku.ai.LocalAiTest
    ./gradlew.bat -p tools/ai-check run --args="<model.litertlm> ../../app/build/mock_prompts.tsv <out.txt>"

Model files (from the official litert-community listings, checked by SHA-256 in the app):
gemma-4-E2B-it.litertlm and qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm.
