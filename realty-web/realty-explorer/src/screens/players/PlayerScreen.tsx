import { Alert, Card, Col, Flex, Result, Row, Skeleton, Statistic, Typography } from "antd";
import type { ApiClient } from "../../api/client";
import { useQuery } from "../../api/useQuery";
import { formatCount } from "../../ui/format";
import { Page } from "../../ui/Page";
import { playerLabel } from "../../ui/PlayerLink";
import { Holdings, useHoldings } from "../parties/Holdings";

const { Title, Text } = Typography;

type Props = { client: ApiClient; id: string };

/**
 * A player's holdings -- the counts behind `/realty list`, then the list itself.
 *
 * The id in the URL is a UUID, which the database answers alone, so this page keeps
 * working while the module that names players is down; the name is simply absent.
 */
export function PlayerScreen({ client, id }: Props) {
  const holdings = useHoldings(client, "personal", id);
  const summary = useQuery(
    () => client.GET("/v1/players/summary", { params: { query: { player: id } } }),
    [client, id],
  );
  if (summary.status === "error" && summary.error.httpStatus === 400) {
    return (
      <Page>
        <Result status="warning" title="That is not a player id" subTitle={<Text code>{id}</Text>} />
      </Page>
    );
  }
  if (summary.status === "error") {
    return <Page><Alert type="error" showIcon message="Could not load this player." /></Page>;
  }

  const player = summary.status === "ready" ? summary.data.player : undefined;

  return (
    <Page width={960}>
      <Flex vertical gap={2} style={{ marginBottom: 20 }}>
        <Title level={1} style={{ margin: 0 }}>
          {player ? playerLabel(player) : <Skeleton.Input active size="large" />}
        </Title>
        <Text type="secondary" copyable={{ text: id }} style={{ fontFamily: "monospace", fontSize: 12 }}>
          {id}
        </Text>
      </Flex>

      <Row gutter={[16, 16]} style={{ marginBottom: 24 }}>
        <Col xs={12} md={6}>
          <Card size="small">
            <Statistic
              title="Titles held"
              loading={summary.status === "loading"}
              value={summary.status === "ready" ? summary.data.titleHeld : undefined}
            />
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card size="small">
            <Statistic
              title="Landlord of"
              loading={summary.status === "loading"}
              value={summary.status === "ready" ? summary.data.landlordOf : undefined}
            />
            {summary.status === "ready" && summary.data.landlordOf > 0 && (
              <Text type="secondary" style={{ fontSize: 12 }}>
                {formatCount(summary.data.occupiedLandlordOf)} let,{" "}
                {formatCount(summary.data.landlordOf - summary.data.occupiedLandlordOf)} vacant
              </Text>
            )}
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card size="small">
            <Statistic
              title="Renting"
              loading={summary.status === "loading"}
              value={summary.status === "ready" ? summary.data.renting : undefined}
            />
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card size="small">
            <Statistic
              title="Authority over"
              loading={summary.status === "loading"}
              value={summary.status === "ready" ? summary.data.authorityOver : undefined}
            />
          </Card>
        </Col>
      </Row>

      <Holdings holdings={holdings} />
    </Page>
  );
}
