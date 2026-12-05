import { test, expect, sleep } from '@plugwright/runner';
import { database, realtyReady, rte } from './support/realty.js';

test('Realty, the companion and their dependencies load', { requires: { consoleOutput: 'full' } }, async ({ server }) => {
    const plugins = await server.execute('plugins');
    for (const plugin of ['Realty', 'RealtyE2E', 'WorldGuard', 'WorldEdit', 'Vault', 'Essentials', 'ViaVersion', 'ViaBackwards']) {
        expect(plugins).toContain(plugin);
    }
    await realtyReady(server);
});

test('the test database is Realty\'s, with the performance schema on', async ({ server }) => {
    await realtyReady(server);
    const db = await database();
    try {
        const [tables] = await db.query<any[]>("SHOW TABLES LIKE 'RealtySign'");
        expect(tables.length).toBe(1);
        const [schema] = await db.query<any[]>("SHOW VARIABLES LIKE 'performance_schema'");
        expect(schema[0].Value).toBe('ON');
    } finally {
        await db.end();
    }
    expect(await rte(server, 'ping')).toBe('realty=true');
});

test('a bot joins as a 26.1 client and stays connected', async ({ player }) => {
    expect(player.bot.version).toBe('26.1');
    // The server kicks a client whose movement it cannot accept, about a second in.
    await sleep(4000);
    expect(player.bot.entity).toBeDefined();
});
