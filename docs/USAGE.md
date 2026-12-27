# Reading and subscriptions

[PRSS](../README.md) · [Privacy and permissions](../PRIVACY.md)

## Add or reconnect a feed

Choose **Feeds → Add feed**. Paste an HTTPS address and tap **Find feed**.
If discovery fails, try the publisher's direct RSS or Atom URL. For a private
link, use the complete address the publisher supplied.

For HTTP Basic, a bearer token or a custom header, choose **Authentication**
and **Test connection**. A website login in your browser does not sign PRSS in.
If access expires, open the feed and choose **Feed settings → Authentication**.
Enter the replacement secret. Leaving it blank keeps the stored secret for that
method. Choose **None** to remove authentication. Retry with **Refresh now**.

## Read and save

Use **All** or **Unread** in Latest or an individual feed. **Mark all read**
applies to the current list, so use the feed view to limit it to one source.
Opening an article normally marks it read. Use **Mark unread** to put it back
or change **Mark read when opened** in Feed settings.

Use the article menu to save an item. Saved items survive read status changes,
age and count limits, and feed removal. Unsaving an item from a removed feed
can remove its last local copy.

The app follows the system theme by default. The reader starts in Sepia.
Choose Match app, Light, Sepia or Dark in the reader to change the reading
palette independently.

## Manage storage and connections

- **Keep articles offline** stores the text the feed supplies. Switching it off
  discards unsaved article bodies but keeps available summaries. Turning it back
  on can only restore articles still supplied by the feed.
- **Settings → Sync** controls refresh on launch and background refresh. To use
  a different interval or network for one feed, turn off **Use global schedule**
  in its settings. Android may delay scheduled work.
- Set **Download thumbnails** to **Never** to stop new image downloads for that
  feed. **Settings → Clear thumbnail cache** clears cached images across feeds.
- **Feed settings → Remove feed** removes the subscription and unsaved articles.
  Save anything you want to keep first.

## Transfer subscriptions

Use **Settings → Export OPML** and choose **Exclude private links** for a list
you plan to share. Review the file before sharing. A URL may itself grant access.
**Include private links** writes those URLs in plain text.

Choose **Settings → Import OPML** and pick the file on the destination device.
Re-enter authentication where needed. OPML transfers subscriptions only. It
leaves saved articles, read status and settings behind.
