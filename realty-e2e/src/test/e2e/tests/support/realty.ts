import { expect, sleep, waitUntil, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import mysql from 'mysql2/promise';

/**
 * What the specs share: the companion's `rte` hooks, a view of the database, and a count of the
 * block updates a bot receives for one position.
 */

/** Runs `rte <cmd>` and returns its one-line reply. A reply starting `error=` throws. */
export async function rte(server: ServerWrapper, cmd: string): Promise<string> {
    const reply = (await server.execute(`rte ${cmd}`)).trim();
    if (reply.startsWith('error=') || reply.startsWith('unknown subcommand')) {
        throw new Error(`rte ${cmd} answered: ${reply}`);
    }
    return reply;
}

/** Waits for work an `rte` command queued under `key` and returns its result. */
export async function settled(server: ServerWrapper, key: string, timeout = 15000): Promise<string> {
    const deadline = Date.now() + timeout;
    for (;;) {
        const reply = await rte(server, `await ${key}`);
        const done = /^state=done result=(.*)$/.exec(reply);
        if (done) {
            return done[1];
        }
        if (Date.now() > deadline) {
            throw new Error(`${key} still ${reply} after ${timeout} ms`);
        }
        await sleep(100);
    }
}

/** Waits until Realty has finished enabling. */
export async function realtyReady(server: ServerWrapper): Promise<void> {
    await waitUntil(async () => (await rte(server, 'ping')) === 'realty=true',
        { timeout: 30000, message: 'Realty never registered its API' });
}

/** A WorldGuard region over the whole height, registered as a Realty freehold for sale. */
export async function freehold(server: ServerWrapper, id: string, x1: number, z1: number, x2: number, z2: number): Promise<void> {
    await realtyReady(server);
    await rte(server, `region ${id} ${x1} ${z1} ${x2} ${z2}`);
    expect(await settled(server, `region:${id}`)).toBe('Success');
}

/** A sign block, on stone, registered with Realty for the region. */
export async function sign(server: ServerWrapper, region: string, x: number, y: number, z: number): Promise<void> {
    await rte(server, `sign ${region} ${x} ${y} ${z}`);
    expect(await settled(server, `sign:${x},${y},${z}`)).toBe('Success');
}

export type Lines = string[] | 'unloaded' | 'not a sign';

/** The sign's front lines as plain text, read without loading its chunk. */
export async function lines(server: ServerWrapper, x: number, y: number, z: number): Promise<Lines> {
    const reply = await rte(server, `lines ${x} ${y} ${z}`);
    if (reply === 'loaded=false') {
        return 'unloaded';
    }
    const found = /^loaded=true sign=(true|false)(?: lines=(.*))?$/.exec(reply);
    if (!found) {
        throw new Error(`rte lines answered: ${reply}`);
    }
    return found[1] === 'true' ? found[2].split('|') : 'not a sign';
}

/** The chunk that holds a block column. */
export function chunkOf(x: number, z: number): [number, number] {
    return [Math.floor(x / 16), Math.floor(z / 16)];
}

/** Unloads the chunk holding (x, z), retrying while something still holds it. */
export async function unload(server: ServerWrapper, x: number, z: number): Promise<void> {
    const [cx, cz] = chunkOf(x, z);
    await waitUntil(async () => {
        await rte(server, `unload ${cx} ${cz}`);
        return (await rte(server, `loaded ${cx} ${cz}`)) === 'loaded=false';
    }, { timeout: 15000, interval: 500, message: `chunk ${cx},${cz} never unloaded` });
}

/**
 * A stone floor around (x, z) at y - 1, for a bot to stand on in the sky. Through the companion,
 * because /fill refuses a chunk that is not loaded.
 */
export async function floor(server: ServerWrapper, x: number, y: number, z: number): Promise<void> {
    await rte(server, `floor ${x} ${y} ${z}`);
}

export interface ChunkLoads {
    /** Every ChunkLoadEvent the server has fired since it started. */
    loads: number;
    /** The ticks in which at least one of them fired. */
    ticks: number;
}

export async function chunkLoads(server: ServerWrapper): Promise<ChunkLoads> {
    const found = /^chunkloads=(\d+) ticks=(\d+)$/.exec(await rte(server, 'chunkloads'));
    if (!found) {
        throw new Error('rte chunkloads gave no count');
    }
    return { loads: Number(found[1]), ticks: Number(found[2]) };
}

/** The UUID of the world the tests use. */
export async function worldId(server: ServerWrapper): Promise<string> {
    const found = /^world=(.*)$/.exec(await rte(server, 'world'));
    if (!found) {
        throw new Error('rte world gave no id');
    }
    return found[1];
}

/** The test database, started by startE2eDb from compose.e2e.yml. */
export async function database(): Promise<mysql.Connection> {
    return mysql.createConnection({ host: '127.0.0.1', port: 3317, user: 'root', password: 'root', database: 'realty' });
}

export interface SignQueries {
    /** How many chunk sign queries ran. */
    queries: number;
    /** How many rows they read between them. */
    rowsExamined: number;
}

/**
 * The chunk sign queries Realty has sent, from the performance schema: every SELECT from
 * RealtySign by block range, or by FLOOR(block / 16) as Realty did before it batched them, so
 * the specs can be run against either. Each count of chunks in a batch is a statement of its
 * own shape, so they are summed.
 */
export async function signQueries(db: mysql.Connection): Promise<SignQueries> {
    const [rows] = await db.query<mysql.RowDataPacket[]>(`
        SELECT COALESCE(SUM(COUNT_STAR), 0) AS queries, COALESCE(SUM(SUM_ROWS_EXAMINED), 0) AS rowsExamined
        FROM performance_schema.events_statements_summary_by_digest
        WHERE DIGEST_TEXT LIKE 'SELECT%FROM%RealtySign%'
        AND (DIGEST_TEXT LIKE '%BETWEEN%' OR DIGEST_TEXT LIKE '%FLOOR%')`);
    return { queries: Number(rows[0].queries), rowsExamined: Number(rows[0].rowsExamined) };
}

/** Counts the block and block-entity updates a bot receives for one position. */
export interface UpdateWatch {
    count(): number;
    reset(): void;
    stop(): void;
}

/**
 * Watches the packets the server sends a bot for the block at (x, y, z): a block change, the
 * block entity's data, or a section update holding it. A sign rewritten with update() sends the
 * block entity's data to every player who has the chunk, even when the text did not change.
 */
export function watchUpdates(player: PlayerWrapper, x: number, y: number, z: number): UpdateWatch {
    const client: any = (player.bot as any)._client;
    let seen = 0;
    const at = (location: any) => location && location.x === x && location.y === y && location.z === z;
    const listener = (data: any, meta: { name: string }) => {
        if ((meta.name === 'tile_entity_data' || meta.name === 'block_change') && at(data.location)) {
            seen++;
        } else if (meta.name === 'multi_block_change') {
            const section = data.chunkCoordinates;
            if (section && section.x === Math.floor(x / 16) && section.y === Math.floor(y / 16)
                    && section.z === Math.floor(z / 16)) {
                seen++;
            }
        }
    };
    client.on('packet', listener);
    return {
        count: () => seen,
        reset: () => { seen = 0; },
        stop: () => client.removeListener('packet', listener),
    };
}

/** Whether the server opened the sign editor for the bot within `ms`. */
export function editorOpens(player: PlayerWrapper, ms: number): Promise<boolean> {
    const client: any = (player.bot as any)._client;
    return new Promise(resolve => {
        const listener = (_data: unknown, meta: { name: string }) => {
            if (meta.name === 'open_sign_entity') {
                done(true);
            }
        };
        const timer = setTimeout(() => done(false), ms);
        function done(opened: boolean) {
            clearTimeout(timer);
            client.removeListener('packet', listener);
            resolve(opened);
        }
        client.on('packet', listener);
    });
}

/** Teleports the bot and waits until its client has the block it will stand on. */
export async function standAt(server: ServerWrapper, player: PlayerWrapper, x: number, y: number, z: number): Promise<void> {
    await server.execute(`tp ${player.username} ${x + 0.5} ${y} ${z + 0.5}`);
    await waitUntil(() => {
        const position = player.bot.entity?.position;
        return position !== undefined && Math.abs(position.x - (x + 0.5)) < 0.01 && Math.abs(position.z - (z + 0.5)) < 0.01
            && player.bot.blockAt(position.offset(0, -1, 0))?.name === 'stone';
    }, { timeout: 30000, message: `${player.username} never stood at ${x},${y},${z}` });
}
