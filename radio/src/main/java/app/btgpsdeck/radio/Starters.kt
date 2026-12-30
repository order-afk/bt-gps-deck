package app.btgpsdeck.radio

/**
 * So that the radio plays without a search. From Radio Browser. On 2026-12-30 each of them answered and sent sound. An address
 * can change at any time, and then the search has the new one.
 */
internal val STARTERS = listOf(
    Station("854b217a-2d13-466e-bbee-dcd24304c274", "TRT FM", "https://trt.radyotvonline.net/trtfm", 129),
    Station("837f9f9d-dcae-44a9-acc8-9bd6be8de720", "Best FM", "https://ssldyg.radyotvonline.com/best/bestfm.stream/playlist.m3u8", 128, hls = true),
    Station("a96f83d1-d225-4eda-91cd-1a99dc230032", "Alem FM", "https://turkmedya.radyotvonline.net/alemfmaac", 128),
    Station("9ea7ed4e-d777-4e94-bd45-23abfaeaf2d6", "Kiss Türk", "https://kiss.radyotvonline.net/kissturk", 128),
    Station("5e4306b6-eed8-441a-b0fd-7bf61534144b", "TRT Radyo 1", "https://trt.radyotvonline.net/trt1", 129),
)
