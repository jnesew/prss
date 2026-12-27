# Privacy and permissions

[PRSS](README.md) stores subscriptions, articles, reading state and preferences
on the device. It has no family account, advertising, analytics or automatic
crash uploads.

## When PRSS connects

- Finding a feed contacts the address you enter and may follow redirects or try
  feed links advertised by the site. Refresh contacts your feed providers.
  A provider can see requests from your network.
- **Refresh when app opens** and **Background refresh** start enabled. Turn both
  off under **Settings → Sync** to stop automatic feed refresh. Manual refresh
  and discovery still work.
- Viewing a feed can request thumbnails from image hosts named in the feed.
  These requests omit feed authentication. Select **Download thumbnails → Never**
  in that feed's settings to disable downloads.
- The reader displays feed text without fetching inline images. Opening a web
  link hands the URL to another app, which has its own network and privacy settings.

Offline storage controls how much text stays on device. It does not block requests.

## Storage and exports

Android Keystore protects the key PRSS uses to encrypt stored feed and site
addresses and authentication fields. PRSS sends authentication headers only to
the original HTTPS origin, including its port. Article text, titles, article
links, reading history and cached images can contain private information.
The database and preferences are excluded from Android backup and device transfer.

Android's document picker lets you choose an OPML file or export destination.
The selected provider may sync files online. PRSS omits separate authentication
fields from exports. It can filter authenticated feeds and links it recognizes
as sensitive, but cannot identify every private URL. Review exports before sharing.

[Removing a feed](docs/USAGE.md#manage-storage-and-connections) preserves saved
articles. Clearing app data removes local subscriptions and saved articles.
Exported files remain where you saved them.

## Android permissions

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Discover feeds, refresh articles and download optional thumbnails. |
| `ACCESS_NETWORK_STATE` | Apply network preferences to refreshes and thumbnails. |
| `RECEIVE_BOOT_COMPLETED` | Let Android keep scheduled refresh work across restarts. |
