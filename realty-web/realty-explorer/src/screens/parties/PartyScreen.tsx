import { Alert, Flex, Result, Skeleton, Typography } from "antd";
import { useEffect, useState } from "react";
import type { ApiClient } from "../../api/client";
import type { components } from "../../api/schema";
import { Page } from "../../ui/Page";
import { playerLabel } from "../../ui/PlayerLink";
import { Holdings, useHoldings } from "./Holdings";

const { Title, Text } = Typography;

type PartyRef = components["schemas"]["PartyRef"];

type Props = { client: ApiClient; kind: string; id: string };

/**
 * What a firm, a government account or a permission group holds. Who works for it is not
 * here, because the API does not publish that.
 */
export function PartyScreen({ client, kind, id }: Props) {
  // The kind comes from the URL; the API answers 400 to one it does not know.
  const holdings = useHoldings(client, kind as PartyRef["kind"], id);
  const { result } = holdings;
  // Kept while another part or page loads, so the heading does not blink.
  const [party, setParty] = useState<PartyRef>();
  useEffect(() => {
    if (result.status === "ready") setParty(result.data.player);
  }, [result]);

  if (result.status === "error" && (result.error.httpStatus === 400 || result.error.httpStatus === 404)) {
    return (
      <Page>
        <Result status="warning" title="There is no such owner" subTitle={<Text code>{`${kind} ${id}`}</Text>} />
      </Page>
    );
  }
  if (result.status === "error") {
    return <Page><Alert type="error" showIcon message="Could not load this owner." /></Page>;
  }

  return (
    <Page width={960}>
      <Flex vertical gap={2} style={{ marginBottom: 20 }}>
        <Title level={1} style={{ margin: 0, overflowWrap: "anywhere" }}>
          {party ? playerLabel(party) : <Skeleton.Input active size="large" />}
        </Title>
      </Flex>
      <Holdings holdings={holdings} />
    </Page>
  );
}
