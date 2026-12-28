// 장소 후보별 이동 시간 API 부하 테스트 (동기 계산 기준값)
//
// 준비: 로컬 DB에 역·음식점·지하철 구간을 적재하고 서버를 켠다 (docs/load-test.md).
// 실행 (k6를 설치하지 않았으면 Docker):
//   docker run --rm -i -e BASE_URL=http://host.docker.internal:8080 grafana/k6 run - < perf/venue-travel-times.js
//
// setup에서 실제 API로 데이터를 만든다: 사용자 10명(집 근처역이 서로 다른 동네) → 회식 1개(회사 테헤란로 152)
// → 9명 참여 → 장소 후보 10개(직접 입력, 서울 곳곳의 역). 회식 만들기·참여는 행안부 좌표 API를 부르므로 .env에 JUSO_COORD_API_KEY가 있어야 한다.
// 그다음 가상 사용자(VUS)들이 참여자 10명의 토큰으로 GET /travel-times를 계속 부른다.
import http from 'k6/http';
import { check, fail } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

export const options = {
  scenarios: {
    travel_times: {
      executor: 'constant-vus',
      vus: Number(__ENV.VUS || 20),
      duration: __ENV.DURATION || '30s',
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  thresholds: {
    // 기준값 측정이 목적이라 실패율만 본다
    http_req_failed: ['rate<0.01'],
  },
};

// 회식 회사: 서울특별시 강남구 테헤란로 152 (행안부 주소 검색 결과의 addressKey)
const OFFICE = {
  officeRoadAddress: '서울특별시 강남구 테헤란로 152',
  officeAddressKey: '1168010100-116803122010-0-152-0',
};

// 참여자 10명의 집 근처역 (수도권 여러 노선·지역에 흩어 둔다)
const HOME_STATIONS = ['잠실', '홍대입구', '수원', '부평', '노원', '판교', '김포공항', '의정부', '사당', '왕십리'];
// 장소 후보 10개의 역 (직접 입력 후보)
const VENUE_STATIONS = ['강남', '시청', '홍대입구', '여의도', '건대입구', '성수', '을지로3가', '신촌', '종로3가', '판교'];
const CANDIDATES = VENUE_STATIONS.length;

function json(response, what) {
  if (response.status >= 300) {
    fail(`${what} 실패: ${response.status} ${response.body}`);
  }
  return response.json('data');
}

function stationId(name) {
  const stations = json(http.get(`${BASE_URL}/api/stations?query=${encodeURIComponent(name)}`), '역 검색');
  if (stations.length === 0) {
    fail(`역이 없습니다: ${name} (역을 먼저 적재하세요)`);
  }
  return stations[0].stationId;
}

function post(path, body, token) {
  const headers = { 'Content-Type': 'application/json' };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return http.post(`${BASE_URL}${path}`, JSON.stringify(body), { headers });
}

function get(path, token) {
  return http.get(`${BASE_URL}${path}`, { headers: { Authorization: `Bearer ${token}` } });
}

export function setup() {
  const users = HOME_STATIONS.map((stationName, i) =>
    json(post('/api/users', { name: `부하${i + 1}`, homeStationId: stationId(stationName) }), '사용자 만들기'));

  const host = users[0];
  const room = json(post('/api/rooms', {
    type: 'FLASH', title: '부하 테스트 회식', ...OFFICE, startTime: '19:00', duration: 'TWO_HOURS',
  }, host.token), '회식 만들기');
  users.slice(1).forEach((user) => {
    json(post(`/api/rooms/invite/${room.code}/members`, { ...OFFICE }, user.token), '회식 참여');
  });

  VENUE_STATIONS.forEach((stationName) => {
    json(post(`/api/rooms/${room.roomId}/venue-candidates`,
      { name: `${stationName} 회식집`, stationId: stationId(stationName), category: 'MEAT' }, host.token),
    '장소 후보 추가');
  });

  const sample = json(get(`/api/rooms/${room.roomId}/venue-candidates/travel-times`, host.token), '이동 시간');
  console.log(`회식 ${room.roomId}: 참여자 ${users.length}명, 후보 ${sample.candidates.length}개, `
    + `첫 후보 ${JSON.stringify(sample.candidates[0])}`);
  return { roomId: room.roomId, tokens: users.map((user) => user.token) };
}

export default function (data) {
  const token = data.tokens[(__VU + __ITER) % data.tokens.length];
  const response = get(`/api/rooms/${data.roomId}/venue-candidates/travel-times`, token);
  check(response, {
    'status 200': (r) => r.status === 200,
    [`후보 ${CANDIDATES}개`]: (r) => r.json('data.candidates').length === CANDIDATES,
  });
}
