![image](https://raw.githubusercontent.com/AshiVered/support-israel-banner/main/assets/support-israel-banner.jpg)


# Android-Safe-browser
A simple GeckoView based browser with a whitelist of allowed URLs.
It downloads content using the Phone's internal downloader.

[![Get it on Google Play](assets/google-play-badge.png)](https://play.google.com/store/apps/details?id=aiv.ashivered.safebrowser)

## TODO list
* ~Move to base on Mozzila GeckoView, no Android System WebView~ DONE!
* ~Load url list&catgories list from server, for example with json.~ DONE!

## Sites and categories (catalog.json)
The home screen is native. Its categories and sites, and the whitelist, all come from one JSON file:
`https://ashivered.github.io/SafeBrowserResources/catalog.json`

To use your own file, change this line in `app/src/main/java/aiv/ashivered/safebrowser/MainActivity.java`:

```java
    private static final String URL_CATALOG  = "https://ashivered.github.io/SafeBrowserResources/catalog.json";
```

A copy is bundled in `app/src/main/assets/catalog.json` and used until the server answers (or when it can't be reached).
The last downloaded version is cached, so the app also works offline. The source file is `server/catalog.json`.

```json
{
  "schema": 1,
  "categories": [
    {
      "id": "banks",
      "name": "בנקים",
      "sites": [
        { "name": "לאומי", "url": "https://www.leumi.co.il/", "icon": "https://.../favicon.png" }
      ]
    },
    { "id": "news", "name": "חדשות", "news": true, "sites": [] }
  ],
  "hosts": [
    { "host": "example.org" },
    { "host": "news.example.org", "news": true }
  ]
}
```

* Every site's host is allowed, including its subdomains (`www.` is ignored).
* `hosts`: extra allowed hosts that have no tile on the home screen.
* `"news": true` (on a category, site or host): hidden and blocked when "block news sites" is on.
* `icon` is optional. Without it the tile shows the site's favicon from Google's favicon service.

## Donate me

This is an open-source project, developed with love and dedicated to its users. I invested a great deal of time in it without any compensation. If you would like to show your appreciation, you can donate using the following link.

https://ko-fi.com/ashivered


