# Curtain: how to install and set it up

Curtain is a player for your own sources. It comes with no films, series, channels or links. You add your own accounts and links, and you are responsible for having the right to use them.

## Will it run on my TV?

It runs on Fire TVs and Fire TV Sticks with Fire OS 6 or later. It cannot run on Fire TVs with Vega OS, such as the Fire TV Stick 4K Select and the 2026 Fire TV Stick HD.

To check: Settings, My Fire TV, About.

## Install it with the remote

1. On the TV, get the free app **Downloader** from Amazon's Appstore.
2. Go to Settings, My Fire TV, About, and press OK on the first line seven times. This opens a new menu called Developer options.
3. Go to Settings, My Fire TV, Developer options, Install unknown apps, and turn on **Downloader**.
4. Open Downloader, allow it to use files, and type this address: **github.com/o6ori/tv-streaming-app/releases** . Then choose the newest version and the file **app-full-armeabi-v7a-release.apk**, which fits every Fire TV that can run Curtain
5. When the file is there, choose Install.

If Downloader is missing from the list in step 3, check for updates under Settings, My Fire TV, About. Amazon had a fault there in autumn 2026.

If Amazon says that the installation is blocked, please don't try to get around it. Let us know which TV you have.

## Sign in

From version 1.0.14 on, Curtain first asks you to sign in. Scan the code on the TV with your phone's camera, make an account with your email address and a password, and press Connect for your TV. The account keeps your profiles, your list, where you stopped and your settings the same on every TV you sign in on. Your keys, links and profile PINs stay on each TV.

Want your own picture on your profile? Open the profile at the top left, choose Manage profiles, then your profile and Edit, and choose "Choose a photo on your phone". The picture stays on that TV.

Curtain sends no emails, so a forgotten password can't be reset. Use an email address of your own and keep the password somewhere safe. [What the account holds](https://o6ori.github.io/tv-streaming-app/privacy.html).

## First start

The app opens with a short list of five steps. You can skip any of them; what is left stays at the top of Home under "Finish setting up".

1. **Set up from your phone.** Choose Show the code and scan it. The phone has to be on the same Wi-Fi as the TV. On the phone page you can add your debrid key, your addon's address and the other keys in one go.
2. **Connect a service.** Only needed if you didn't do it on the phone. AllDebrid is the debrid service this app has been tried with; the others are built in but untested.
3. **Add an addon.** The app lists titles by itself, but it can't play anything until you add the address of an addon that has streams.
4. **Check this TV.** Finds out what your TV can show and how fast your connection is. It takes about five minutes.
5. **Play something.** Choose a title on Home.

Also add a free key from themoviedb.org on the phone page. It gives more rows, pictures and descriptions. Without it, Home has only a few rows.

Optional, on the same page: Trakt, SIMKL or AniList to keep track of what you watched, and free keys from highlightly.net (games and scores), mdblist.com (more ratings) and doesthedogdie.com (content warnings).

## Good to know

- Hold OK on a card for more choices.
- Your keys and links stay on your TV. On another TV you add them again, or restore a backup that holds them.
- On https://o6ori.github.io/tv-streaming-app/ you can disconnect a TV, download your data or delete your account.
- Make a backup on the phone page before you change anything big. Give it a PIN if it should include your keys.
- Curtain looks for new versions itself and asks before it installs one. Fire TV may ask you once to allow Curtain to install apps. Don't uninstall first, because that deletes your settings.
- If something doesn't work, the phone page has a report to send. It holds no keys, links or titles.

## Licence

Curtain is free software under the GNU GPL v3, based on Nuvio Arc and NuvioTV. It is not connected to them or to Amazon. The source code is at https://github.com/o6ori/tv-streaming-app.
