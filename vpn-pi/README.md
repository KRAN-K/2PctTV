# Your own VPN for 2%TV, on a Raspberry Pi

Friends and family stream through your home internet. They need no account and no other app, only 2%TV and an invite from you.

**Know this first**

- Everything they watch leaves through your home, so to the outside world it was you. Invite only people you trust.
- It uses your **upload** speed. An HD stream takes about 5 Mbit/s and a 4K stream about 25.
- It does nothing useful for TVs inside your own home.
- Torrent ports are closed unless you open them. That stops most torrents, not every one.
- Guests can reach the internet only: not your Pi, not your other devices, not each other.

## Set up the Pi (once)

You need Raspberry Pi OS (64-bit) and a Pi that stays on.

1. Get a free name at [duckdns.org](https://www.duckdns.org), such as `smith-home`, and keep the page open for its token. Home addresses change; this name follows yours, so invites keep working.
2. On the Pi:

   ```bash
   curl -fsSLO https://raw.githubusercontent.com/KRAN-K/2PctTV/main/vpn-pi/2pct-vpn
   sudo bash 2pct-vpn setup --duckdns smith-home
   ```

3. Read what it says about your router. It tries to open the port by itself. If it can't, forward **UDP 51820** to the Pi in the router's settings, and give the Pi a fixed address there.
   If it says **BLOCKED**, ask your internet provider for a public IPv4 address.

## Let people join with a code

The easiest way. Choose your own number of 4 to 12 digits; longer is safer.

```bash
sudo 2pct-vpn code NUMBER
```

They need 2%TV 1.7.63 or later: Settings > VPN, type the code, press Join. The home name must be your DuckDNS name.

- The code is kept on the Pi, not in the app. After 10 wrong tries in a day nobody can join until the next day, or until you run the command again.
- Up to 25 devices can join this way. `sudo 2pct-vpn code off` stops new ones; those who joined keep working. Turn it off once everyone is in.
- It opens one more port, **TCP 51821**, and gets a free certificate from Let's Encrypt, whose terms you accept by running it. Certificates are listed publicly, so your DuckDNS name can be looked up.

## Or send an invite

```bash
sudo 2pct-vpn add mom-tv
```

Make one invite per device; two devices on the same invite knock each other off. Send it privately, as the file or the text from the code.

They need 2%TV 1.7.61 or later:

- **TV:** Settings > VPN, scan the code on the TV with the phone, then choose the file or paste the text.
- **Phone:** Settings > VPN > Choose file, or Paste text.

After that it is one switch, and it connects by itself when 2%TV opens.

## Later

| Command | What it does |
|---|---|
| `sudo 2pct-vpn list` | who is connected |
| `sudo 2pct-vpn remove mom-tv` | cuts that device off at once |
| `sudo 2pct-vpn show mom-tv` | shows the invite again |
| `sudo 2pct-vpn code` | shows the code, and whether it is locked |
| `sudo 2pct-vpn check` | finds what is wrong |
| `sudo 2pct-vpn ports all` | allows every port, if a stream needs it (`ports web` to undo) |
| `sudo 2pct-vpn uninstall` | removes everything |

`test.sh` tries all of this on a pretend network. Run it only on a throwaway Linux machine.
