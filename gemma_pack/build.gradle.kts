// The Gemma model for the AI coach, delivered by Google Play on demand (Play Asset Delivery).
// Put the model at src/main/assets/gemma/model.task before building the release bundle; it's
// not in git (GitHub limits files to 100 MB). See gemma_pack/README.md.
plugins {
    id("com.android.asset-pack")
}

assetPack {
    packName.set("gemma_pack")
    dynamicDelivery {
        deliveryType.set("on-demand")
    }
}
