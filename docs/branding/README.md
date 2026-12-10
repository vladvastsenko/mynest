# Approved MyNest branding
The exact three approved illustrations are supplied as a separate asset pack because the current GitHub connector cannot directly upload generated binary files. Extract the pack at the repository root and commit the files. The app automatically uses the approved icon and splash when present; development builds fall back to the existing vector until then. Release builds reject missing or changed original assets.

- app/src/main/res/drawable-nodpi/mynest_brand_icon.png — original 1254x1254.
- app/src/main/res/drawable-nodpi/mynest_welcome.png — original 941x1672.
- docs/branding/mynest_promo.png — original 1672x941; website hero illustration, not an actual Android screenshot.
- docs/branding/mynest_play_icon.png — optional 512x512 export for store listing.

No artwork is regenerated. First launch offers all 25 languages in a flag dropdown over the welcome artwork, followed by Continue. Once onboarded, a new activity launch shows the artwork for 2,000 ms; configuration changes retain the deadline. App lock and Free/Premium gate remain in place. Ads are disabled until welcome completes. The selected language does not set country. The artwork contains the approved English brand tagline. No website repository changed.
