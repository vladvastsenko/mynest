# Approved MyNest branding
The three approved illustrations were uploaded by the owner at the repository root. The exact same Git blobs are now referenced at the Android and website asset paths below. Both debug CI and release validation check their SHA-256 digests, and the launcher and Compose welcome screen reference the bundled artwork directly. Root originals are retained. The optional 512x512 store export remains in the separate branding pack.

- app/src/main/res/drawable-nodpi/mynest_brand_icon.png — original 1254x1254.
- app/src/main/res/drawable-nodpi/mynest_welcome.png — original 941x1672.
- docs/branding/mynest_promo.png — original 1672x941; website hero illustration, not an actual Android screenshot.
- docs/branding/mynest_play_icon.png — optional 512x512 export for store listing.

No artwork is regenerated. First launch offers all 25 languages in a flag dropdown without welcome artwork; Continue opens the app immediately, subject to normal access checks. Once onboarded, a new activity launch shows the artwork for 2,000 ms, with a localized time-of-day greeting at the top and the user's saved name when unlocked and available. A locked app shows only a generic greeting to protect the name. The dashboard no longer repeats the greeting; configuration changes retain the deadline. App lock and Free/Premium gate remain in place. Ads are disabled until welcome completes. The selected language does not set country. The artwork contains the approved English brand tagline. No website repository changed.
