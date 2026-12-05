import { test, expect, sleep, waitForStable, waitUntil } from '@plugwright/runner';
import {
    chunkLoads, database, editorOpens, floor, freehold, lines, settled, sign, signQueries, standAt, unload,
    watchUpdates, worldId, rte,
} from './support/realty.js';

/*
 * Realty's signs on a real server: drawn when their chunk loads, read in a few batched queries,
 * not rewritten when nothing changed, and forgotten when their region is deleted.
 *
 * Every test works far from spawn and from every other test, so no test loads another's chunks.
 * Signs stand at y=200, in the sky, on a stone floor the bot can stand on.
 */

const Y = 200;

/** The lines profiles.yml draws on a sign of `region`, as plain text. */
function forSale(region: string): string[] {
    return ['[For Sale]', region, 'e2e', ''];
}

test('a sign whose chunk loads is drawn from its region\'s profile', async ({ server, player }) => {
    const x = 5000, z = 5000;
    await freehold(server, 'e2e_draw', x - 8, z - 8, x + 8, z + 8);
    await floor(server, x, Y, z);
    await sign(server, 'e2e_draw', x, Y, z);
    // No player holds this chunk, so it may unload before Realty draws the sign it was just
    // given; Realty then leaves the sign alone rather than load the chunk to draw it. Either
    // way, once Realty's step has run, the sign is wiped and saved, so only the chunk-load
    // path can draw it.
    await sleep(1000);
    await rte(server, `blank ${x} ${Y} ${z}`);
    await unload(server, x, z);
    expect(await lines(server, x, Y, z)).toBe('unloaded');

    await standAt(server, player, x, Y, z + 2);

    await waitUntil(async () => JSON.stringify(await lines(server, x, Y, z)) === JSON.stringify(forSale('e2e_draw')),
        { timeout: 15000, message: 'the sign was not drawn when its chunk loaded' });
});

test('a sign whose text has not changed is not sent to players again', async ({ server, player }) => {
    const x = -5000, z = 5000;
    await freehold(server, 'e2e_same', x - 8, z - 8, x + 8, z + 8);
    await floor(server, x, Y, z);
    await sign(server, 'e2e_same', x, Y, z);
    await standAt(server, player, x, Y, z + 2);
    await waitUntil(async () => JSON.stringify(await lines(server, x, Y, z)) === JSON.stringify(forSale('e2e_same')),
        { timeout: 15000 });

    const updates = watchUpdates(player, x, Y, z);
    try {
        await sleep(2000);
        updates.reset();

        // Reload redraws every cached sign from its profile. The text is the same as the sign's,
        // after the sign's copy has been through NBT and back, so nothing is written.
        await server.execute('realty reload');
        await sleep(5000);
        expect(updates.count()).toBe(0);

        // The control: the same reload does write a sign whose text differs, and the bot sees it.
        await rte(server, `blank ${x} ${Y} ${z}`);
        await sleep(1000);
        updates.reset();
        await server.execute('realty reload');
        await waitUntil(async () => JSON.stringify(await lines(server, x, Y, z)) === JSON.stringify(forSale('e2e_same')),
            { timeout: 15000, message: 'reload did not redraw a blanked sign' });
        await waitUntil(() => updates.count() > 0, { timeout: 5000, message: 'the redrawn sign was never sent to the bot' });
    } finally {
        updates.stop();
    }
});

test('the chunks a teleport loads share a few sign queries, each reading few rows', async ({ server, player }) => {
    // Sign rows far from where the bot goes, in one band of x. A query that cannot use the
    // primary key reads all of them every time; one that can never reaches them.
    await freehold(server, 'e2e_bulk', 100000, 0, 102000, 2000);
    const db = await database();
    try {
        const [ids] = await db.query<any[]>(
            "SELECT realtyRegionId FROM RealtyRegion WHERE worldGuardRegionId = 'e2e_bulk'");
        await db.query(`
            INSERT INTO RealtySign (worldId, blockX, blockY, blockZ, realtyRegionId)
            SELECT ?, 100000 + seq, 64, seq, ? FROM seq_0_to_1999`, [await worldId(server), ids[0].realtyRegionId]);

        const x = -9000, z = -9000;
        await floor(server, x, Y, z);
        // Let the floor's own chunk loads be read before counting.
        await sleep(1000);
        const loadsBefore = await chunkLoads(server);
        const before = await signQueries(db);

        await standAt(server, player, x, Y, z);
        // Until the server stops loading chunks around the bot, and Realty has read the last tick's.
        let loads = loadsBefore.loads;
        await waitForStable(async () => {
            const now = (await chunkLoads(server)).loads;
            const same = now === loads;
            loads = now;
            return same;
        }, { duration: 3000, interval: 500, timeout: 120000, message: 'chunks never stopped loading' });

        const after = await signQueries(db);
        const loadsAfter = await chunkLoads(server);
        const loaded = loadsAfter.loads - loadsBefore.loads;
        const ticks = loadsAfter.ticks - loadsBefore.ticks;
        const queries = after.queries - before.queries;
        const rowsExamined = after.rowsExamined - before.rowsExamined;
        console.log(`chunk loads=${loaded} in ${ticks} ticks, sign queries=${queries}, rows examined=${rowsExamined}`);

        expect(loaded).toBeGreaterThan(100);
        expect(queries).toBeGreaterThan(0);
        // One query per chunk would be `loaded`. Batched, it is one per tick that loaded chunks,
        // plus one for every 64 chunks past the first in a tick: at most ticks + loaded / 64.
        expect(queries).toBeLessThan(loaded);
        expect(queries).toBeLessThanOrEqual(ticks + Math.ceil(loaded / 64));
        // A full read of the world would be at least 2000 rows a query.
        expect(rowsExamined).toBeLessThan(queries * 20);
    } finally {
        await db.end();
    }
});

test('a deleted region\'s sign stops being Realty\'s at once', async ({ server, player }) => {
    const x = 5000, z = -5000;
    await freehold(server, 'e2e_gone', x - 8, z - 8, x + 8, z + 8);
    await floor(server, x, Y, z);
    await sign(server, 'e2e_gone', x, Y, z);
    await server.execute(`op ${player.username}`);
    await server.execute(`gamemode survival ${player.username}`);
    await standAt(server, player, x, Y, z + 2);
    await waitUntil(async () => JSON.stringify(await lines(server, x, Y, z)) === JSON.stringify(forSale('e2e_gone')),
        { timeout: 15000 });

    const block = player.bot.blockAt(player.bot.entity.position.offset(0, 0, -2).floored());
    expect(block?.name).toBe('oak_sign');

    // While the sign is Realty's, Realty takes the click and no editor opens.
    const before = editorOpens(player, 2000);
    await player.bot.activateBlock(block!);
    expect(await before).toBe(false);

    await rte(server, 'delete e2e_gone');
    expect(await settled(server, 'delete:e2e_gone')).toBe('Success');

    // The region and its sign row are gone, so the sign is an ordinary sign: the click opens the
    // editor. If Realty still had the sign cached, it would cancel the click and the editor.
    const after = editorOpens(player, 3000);
    await player.bot.activateBlock(block!);
    expect(await after).toBe(true);
});
