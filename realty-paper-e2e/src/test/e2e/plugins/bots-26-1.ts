import { definePlugin } from '@plugwright/runner';

/**
 * Connects every bot as a 26.1 client, whatever version the server is, and has it behave enough
 * like one to stay connected. Taken from pocketshulker, which took it from Families.
 *
 * Plugwright hands a bot the server's own version. The bot library knows protocols up to 26.1,
 * and the server is 26.3, so a bot told to speak 26.3 could not join. ViaVersion and ViaBackwards
 * on the server translate for the older client. Done by wrapping the session's bot factory,
 * because plugwright 3.0.0 has no setting for it.
 */
export const BOT_VERSION = '26.1';

/** The packets a client sends in a tick to say where it is or which way it faces. */
const MOVEMENT_PACKETS = new Set(['position', 'position_look', 'look', 'flying']);

export default definePlugin({
    name: 'bots-26-1',

    setup({ session }) {
        const createBot = session.createBot.bind(session);

        // Plugwright names a bot pw_ plus four random hex digits, and a run makes enough bots
        // for two to draw the same name. A name is a player, so the second would inherit the
        // first one's saved inventory. Each invented name is replaced with one that cannot
        // repeat. A name a test asked for by hand is left alone, so a bot can rejoin as itself.
        const run = Date.now().toString(36).slice(-4);
        let made = 0;
        const unique = (name: string) => /^pw_[0-9a-f]{4}$/.test(name) ? `pw_${run}_${(made++).toString(36)}` : name;

        session.createBot = (options) => {
            const bot = createBot({ ...options, username: unique(options.username), version: BOT_VERSION });

            // A real client ends every tick by telling the server so, and since 26.3 the server
            // refuses a second position packet until it has. A bot that never says so is kicked
            // with invalid_player_movement about a second after joining. So every movement
            // packet is followed by an end of tick, where the packet is written, because the bot
            // sends positions from several places.
            const client: any = (bot as any)._client;
            const write = client.write.bind(client);
            client.write = (name: string, params: unknown) => {
                write(name, params);
                if (MOVEMENT_PACKETS.has(name)) {
                    write('tick_end', {});
                }
            };

            return bot;
        };
    },
});
