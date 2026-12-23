import { Alert, Flex, Skeleton, Space, Tag, Typography } from "antd";
import type { ApiClient } from "../../api/client";
import type { components } from "../../api/schema";
import { useQuery } from "../../api/useQuery";
import { PlayerLink, playerLabel } from "../../ui/PlayerLink";

const { Text } = Typography;

type Party = components["schemas"]["RegionMembersResponse_Party"];

type PartyRef = components["schemas"]["PartyRef"];

type Props = { client: ApiClient; world: string; region: string; titleHolder?: PartyRef | null };

/**
 * Who WorldGuard lets in, which is a different question from who Realty says holds
 * the title. Answered by the game server's module, so its absence is reported as
 * exactly that rather than as an empty list -- "nobody" and "could not ask" differ.
 *
 * The API leaves out the people of an account that holds the title, so that is said too.
 */
export function RegionAccess({ client, world, region, titleHolder }: Props) {
  const members = useQuery(
    () => client.GET("/v1/region/members", { params: { query: { world, region } } }),
    [client, world, region],
  );

  if (members.status === "loading") return <Skeleton active paragraph={{ rows: 3 }} title={false} />;
  if (members.status === "error") {
    if (members.error.httpStatus === 502) {
      return (
        <Alert
          type="info"
          showIcon
          message="Not available right now"
          description="WorldGuard's owner and member lists come through the game server's query-service module, which is not reachable."
        />
      );
    }
    if (members.error.httpStatus === 404) {
      return <Alert type="warning" showIcon message="WorldGuard no longer holds this region." />;
    }
    return <Alert type="error" showIcon message="Could not load this region's access lists." />;
  }

  // A realty-rest older than 2.7.0 does not send it.
  const access = members.data.access ?? [];

  // A group's players are not left out: only an account has staff.
  const unlisted = titleHolder && titleHolder.kind !== "personal" && titleHolder.kind !== "group"
    ? `The people of ${playerLabel(titleHolder)} are not shown.`
    : undefined;

  return (
    <Flex vertical gap={16}>
      <Domain title="Owners" hint="Full control in WorldGuard" party={members.data.owners} unlisted={unlisted} />
      <Domain title="Members" hint="May build, but not manage" party={members.data.members} />
      {access.length > 0 && (
        <div>
          <Heading title="Accounts" hint="Their people may build, and are not listed" />
          <Space size={[6, 4]} wrap>
            {access.map((entry) => <Text key={entry} code>{entry}</Text>)}
          </Space>
        </div>
      )}
    </Flex>
  );
}

function Heading({ title, hint }: { title: string; hint: string }) {
  return (
    <Flex vertical style={{ marginBottom: 6 }}>
      <Text strong>{title}</Text>
      <Text type="secondary" style={{ fontSize: 12 }}>{hint}</Text>
    </Flex>
  );
}

/** WorldGuard's three kinds of entry, kept apart as the API keeps them. */
function Domain({ title, hint, party, unlisted }: { title: string; hint: string; party: Party; unlisted?: string }) {
  const empty = party.players.length + party.playerNames.length + party.groups.length === 0;
  return (
    <div>
      <Heading title={title} hint={hint} />
      {unlisted && <div><Text type="secondary">{unlisted}</Text></div>}
      {empty
        ? !unlisted && <Text type="secondary">Nobody</Text>
        : (
          <Space orientation="vertical" size={6}>
            {party.players.length > 0 && (
              <Space size={[8, 4]} wrap>
                {party.players.map((player) => <PlayerLink key={player.id} player={player} />)}
              </Space>
            )}
            {party.playerNames.length > 0 && (
              <div>
                <Text type="secondary" style={{ fontSize: 12 }}>By name only </Text>
                <Space size={[6, 4]} wrap>
                  {party.playerNames.map((name) => <Text key={name} code>{name}</Text>)}
                </Space>
              </div>
            )}
            {party.groups.length > 0 && (
              <div>
                <Text type="secondary" style={{ fontSize: 12 }}>Groups </Text>
                <Space size={[4, 4]} wrap>
                  {party.groups.map((group) => <Tag key={group}>{group}</Tag>)}
                </Space>
              </div>
            )}
          </Space>
        )}
    </div>
  );
}
