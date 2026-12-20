import { Alert, Card, Empty, Flex, Pagination, Segmented, Skeleton, Typography } from "antd";
import { useState } from "react";
import { Link } from "react-router-dom";
import type { ApiClient } from "../../api/client";
import { regionPath, worldLabel } from "../../api/paths";
import type { components, paths } from "../../api/schema";
import { useQuery } from "../../api/useQuery";
import { formatDate, formatDuration } from "../../ui/format";
import { Rows } from "../../ui/Rows";
import { allowsWorld, useVisibility } from "../../visibility";

const { Title, Text } = Typography;

type RegionRef = components["schemas"]["PlayerRegionsResponse_RegionRef"];
type RentedRef = components["schemas"]["PlayerRegionsResponse_RentedRef"];
export type Category = NonNullable<NonNullable<paths["/v1/players/regions"]["get"]["parameters"]["query"]>["category"]>;

type PartyKind = components["schemas"]["PartyRef"]["kind"];

// The parts of a listing, in the order the API pages them. `authority` holds the
// freeholds the party is authority of; `landlord` holds the leases they let.
const CATEGORIES: ReadonlyArray<{ value: Category; label: string }> = [
  { value: "all", label: "Everything" },
  { value: "owned", label: "Owned" },
  { value: "authority", label: "Authority over" },
  { value: "landlord", label: "Landlord of" },
  { value: "rented", label: "Renting" },
];

const labelOf = (category: Category) => CATEGORIES.find((entry) => entry.value === category)?.label ?? category;

const PAGE_SIZE = 20;

/** One party's holdings, with the part and page the reader chose. */
export function useHoldings(client: ApiClient, kind: PartyKind, id: string) {
  const [category, setCategory] = useState<Category>("all");
  const [page, setPage] = useState(1);
  const result = useQuery(
    () => {
      const query = { page, pageSize: PAGE_SIZE, ...(category === "all" ? {} : { category }) };
      return kind === "personal"
        ? client.GET("/v1/players/regions", { params: { query: { player: id, ...query } } })
        : client.GET("/v1/parties/{kind}/{id}/regions", { params: { path: { kind, id }, query } });
    },
    [client, kind, id, page, category],
  );
  return { kind, result, category, setCategory, page, setPage };
}

/** The regions a party holds, in the API's own groups. Only a player rents. */
export function Holdings({ holdings }: { holdings: ReturnType<typeof useHoldings> }) {
  const { kind, result, category, setCategory, page, setPage } = holdings;
  return (
    <>
    <Flex justify="space-between" align="center" wrap gap={12} style={{ marginBottom: 12 }}>
      <Title level={3} style={{ margin: 0 }}>Holdings</Title>
      <Segmented
        aria-label="Holdings"
        value={category}
        onChange={(value) => { setCategory(value as Category); setPage(1); }}
        options={CATEGORIES.filter((entry) => entry.value !== "rented" || kind === "personal").map((entry) => ({ value: entry.value, label: entry.label }))}
      />
    </Flex>

    {result.status === "loading" && <Skeleton active paragraph={{ rows: 6 }} title={false} />}
    {result.status === "error" && (
      <Alert type="error" showIcon message="Could not load these holdings." />
    )}
    {result.status === "ready" && (
      <Flex vertical gap={16}>
        {result.data.totalCount === 0 && (
          <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Nothing in this category." />
        )}
        {category === "all" && (
          // The four lists share one page offset, exactly as `/realty list` pages
          // them in game: a page boundary can fall inside a category, so a page shows
          // whichever groups land on it rather than four lists paged separately.
          <>
            <Group title={labelOf("owned")} regions={result.data.owned ?? []} />
            <Group title={labelOf("authority")} regions={result.data.authority ?? []} />
            <Group title={labelOf("landlord")} regions={result.data.landlord ?? []} />
            <Group title={labelOf("rented")} regions={result.data.rented ?? []} />
          </>
        )}
        {category !== "all" && (
          // A single category arrives under `regions`; only rented entries carry an end date.
          <Group
            title={labelOf(category)}
            regions={(result.data.regions ?? []) as Array<RegionRef | RentedRef>}
          />
        )}
        {result.data.totalCount > PAGE_SIZE && (
          <Pagination
            current={page}
            pageSize={PAGE_SIZE}
            total={result.data.totalCount}
            showSizeChanger={false}
            onChange={setPage}
          />
        )}
      </Flex>
    )}
    </>
  );
}

function Group({ title, regions: all }: { title: string; regions: ReadonlyArray<RegionRef | RentedRef> }) {
  const visibility = useVisibility();
  // The counts above are the API's and stay server-wide; the list is this site's.
  const regions = all.filter((entry) => allowsWorld(visibility, entry.world));
  if (regions.length === 0) return null;
  return (
    <Card size="small" title={title} role="region" aria-label={title} styles={{ body: { padding: "0 12px" } }}>
      <Rows
        items={regions}
        itemKey={(entry) => `${entry.world.id}/${entry.worldGuardRegionId}`}
        emptyText="Nothing here."
        renderItem={(entry) => (
          <Flex justify="space-between" gap={12} wrap>
            <span>
              <Link to={regionPath(entry.world, entry.worldGuardRegionId)}>{entry.worldGuardRegionId}</Link>
              <Text type="secondary"> in {worldLabel(entry.world)}</Text>
            </span>
            {"endDate" in entry && entry.endDate && (
              <Text type="secondary" style={{ fontSize: 12 }}>
                ends {formatDate(entry.endDate)}
                {entry.secondsRemaining !== null && entry.secondsRemaining !== undefined
                  && `, ${formatDuration(entry.secondsRemaining)} left`}
              </Text>
            )}
          </Flex>
        )}
      />
    </Card>
  );
}
