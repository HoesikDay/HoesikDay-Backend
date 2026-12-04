"""
전국 도시철도역사정보(xlsx)를 수도권 지하철역 CSV로 정제한다.
원본: 공공데이터포털 전국도시철도역사정보표준데이터 (전체_도시철도역사정보_YYYYMMDD.xlsx)

처리 순서
  1. 노선명을 사람들이 부르는 이름으로 바꾼다 (경부선·경인선·경원선 → 1호선 등).
     수도권 밖 도시철도(부산·대구·광주·대전 등)와 자기부상철도는 제외한다.
     표에 없는 노선명이 나오면 조용히 버리지 않고 멈춘다 (새 노선을 놓치지 않기 위해)
  2. 역사 도로명주소의 시·도로 지역(서울/경기/인천)을 정하고, 그 밖의 역은 제외한다
     (1호선 충남 구간, 경춘선 강원 구간)
  3. 좌표가 주소와 맞지 않는 행은 제외한다 (예: 서울 주소인데 경북 좌표)
  4. 역 이름에서 괄호 부제와 끝의 "역"을 떼어 기본 이름으로 맞춘다
     ("청량리(서울시립대입구)", "청량리역" → "청량리")
  5. 같은 (기본 이름, 노선)이 여러 행이면 하나로 합친다
     (경원선 청량리 + 1호선 청량리 → 1호선 청량리, 중복 행 제거)
  6. 원본에 빠진 노선을 같은 역사의 다른 노선 좌표로 보충한다 (2호선 까치산)

출력 컬럼 (UTF-8)
  name, line, region, longitude, latitude, source_code
  - name: 기본 이름 ("강남"). 화면에서 "역"을 붙여 보여준다
  - region: SEOUL / GYEONGGI / INCHEON
  - source_code: 원본 역번호. 운영기관마다 번호 체계가 달라 겹치므로 참고용이다

실행
  python normalize.py --input <원본 xlsx> --output <정제 CSV>
"""

import argparse
import collections
import csv
import math
import re
import sys

from openpyxl import load_workbook

# ---------------------------------------------------------------------------
# 노선
# ---------------------------------------------------------------------------

# 원본 노선명 → 표시 노선명. 원본은 한국철도공사 구간을 법정 노선명으로 적는다
LINE_NAMES = {
    "1호선": "1호선", "경부선": "1호선", "경인선": "1호선", "경원선": "1호선", "장항선": "1호선",
    "2호선": "2호선",
    "3호선": "3호선", "일산선": "3호선",
    "4호선": "4호선", "안산과천선": "4호선", "진접선": "4호선",
    "5호선": "5호선",
    "6호선": "6호선",
    "7호선": "7호선", "도시철도 7호선": "7호선",
    "8호선": "8호선", "수도권 광역철도 8호선": "8호선",
    "수도권 도시철도 9호선": "9호선", "서울 도시철도 9호선": "9호선",
    "분당선": "수인분당선", "수인선": "수인분당선",
    "신분당선": "신분당선",
    "경의중앙선": "경의중앙선",
    "경춘선": "경춘선",
    "경강선": "경강선",
    "서해선": "서해선",
    "인천국제공항선": "공항철도",
    "김포도시철도": "김포골드라인",
    "의정부": "의정부경전철",
    "에버라인": "용인에버라인",
    "수도권 경량도시철도 신림선": "신림선",
    "우이신설선": "우이신설선",
    "인천지하철 1호선": "인천1호선",
    "인천지하철 2호선": "인천2호선",
}

# 제외할 노선: 수도권 밖 도시철도, 인천공항 자기부상철도(운행 중단)
EXCLUDED_LINES = {"동해선", "대경선", "부산김해경전철", "자기부상철도"}
EXCLUDED_LINE_PREFIXES = ("부산 ", "대구 ", "광주", "대전 ")

# ---------------------------------------------------------------------------
# 지역·좌표
# ---------------------------------------------------------------------------

# 주소 첫 단어 → 지역. 원본이 "서울특별시"와 "서울시"를 섞어 쓴다
REGION_BY_SIDO = {
    "서울특별시": "SEOUL", "서울시": "SEOUL", "서울": "SEOUL",
    "경기도": "GYEONGGI", "경기": "GYEONGGI",
    "인천광역시": "INCHEON", "인천시": "INCHEON", "인천": "INCHEON",
}
# 시·도 없이 동부터 적힌 주소: 8호선 별내선 구리 구간(동구릉·구리·장자호수공원)
REGION_BY_DONG = {"인창동": "GYEONGGI", "수택동": "GYEONGGI"}

# 좌표가 주소와 맞는지 보는 범위 (경도, 위도). 다른 지역 좌표가 잘못 들어간 행을 거른다
CAPITAL_LNG, CAPITAL_LAT = (126.0, 128.0), (36.8, 38.4)
SEOUL_LNG, SEOUL_LAT = (126.76, 127.19), (37.41, 37.72)

# 같은 (이름, 노선)인 행을 한 역으로 합쳐도 되는 거리. 같은 역 안 승강장 차이를 넘으면 다른 역으로 본다
SAME_STATION_METERS = 1000

# 원본에 빠진 노선: (이름, 추가할 노선) → 좌표를 빌려올 같은 역사의 노선
#   까치산: 2호선 신정지선 종점인데 원본에는 5호선만 있다 (서울교통공사 역간거리 CSV에는 2호선 까치산이 있음)
ADDED_LINES = {
    ("까치산", "2호선"): "5호선",
}

PARENS = re.compile(r"\(.*?\)")
SPACES = re.compile(r"\s+")


class UnknownLineError(ValueError):
    pass


def display_line(raw):
    """원본 노선명 → 표시 노선명. 제외할 노선이면 None, 모르는 노선이면 UnknownLineError"""
    name = SPACES.sub(" ", raw).strip()
    if name in LINE_NAMES:
        return LINE_NAMES[name]
    if name in EXCLUDED_LINES or name.startswith(EXCLUDED_LINE_PREFIXES):
        return None
    raise UnknownLineError(f"노선명 표에 없는 노선입니다: {name!r} (LINE_NAMES나 EXCLUDED_LINES에 추가하세요)")


def region_of(address):
    """역사 도로명주소 → SEOUL / GYEONGGI / INCHEON, 그 밖이면 None"""
    first = address.split()[0] if address and address.split() else ""
    return REGION_BY_SIDO.get(first) or REGION_BY_DONG.get(first)


def base_name(raw):
    """
    괄호 부제와 끝의 "역"을 뗀 기본 이름.
    "역"은 세 글자 이상일 때만 뗀다: 두 글자 이름이 "역"으로 끝나면 이름의 일부일 수 있다.
    """
    name = SPACES.sub(" ", PARENS.sub("", raw)).strip()
    if name.endswith("역") and len(name) > 2:
        name = name[:-1]
    return name


def to_float(value):
    try:
        return float(value)
    except (TypeError, ValueError):
        return None


def coordinate_matches(region, lng, lat):
    """좌표가 수도권 안이고, 서울 주소면 서울 안인지"""
    if not (CAPITAL_LNG[0] <= lng <= CAPITAL_LNG[1] and CAPITAL_LAT[0] <= lat <= CAPITAL_LAT[1]):
        return False
    if region == "SEOUL":
        return SEOUL_LNG[0] <= lng <= SEOUL_LNG[1] and SEOUL_LAT[0] <= lat <= SEOUL_LAT[1]
    return True


def distance_meters(a, b):
    """두 (경도, 위도) 사이 거리. 1km 안팎 비교용이라 평면 근사로 충분하다"""
    dy = (a[1] - b[1]) * 111_000
    dx = (a[0] - b[0]) * 111_000 * math.cos(math.radians((a[1] + b[1]) / 2))
    return math.hypot(dx, dy)


def read_rows(path):
    """xlsx 첫 시트를 헤더 기준 dict 목록으로 읽는다"""
    sheet = load_workbook(path, read_only=True, data_only=True).worksheets[0]
    rows = sheet.iter_rows(values_only=True)
    header = [str(h).strip() if h is not None else "" for h in next(rows)]
    for row in rows:
        if any(v not in (None, "") for v in row):
            yield dict(zip(header, row))


def normalize(rows, added_lines=ADDED_LINES):
    """
    원본 행 → (정제된 역 목록, 통계, 좌표가 맞지 않아 뺀 행)
    added_lines: 보충 규칙. 기본값은 ADDED_LINES (테스트에서 규칙을 바꿔 넣을 수 있게 인자로 받는다)
    정제된 역은 (name, line) 순으로 정렬해 돌려준다 (같은 입력이면 같은 출력)
    """
    stats = collections.Counter()
    mismatched = []
    stations = {}

    for row in rows:
        stats["원본"] += 1
        line = display_line(str(row["노선명"]))
        if line is None:
            stats["제외: 수도권 밖 노선·자기부상철도"] += 1
            continue

        address = SPACES.sub(" ", str(row["역사도로명주소"] or "")).strip()
        region = region_of(address)
        if region is None:
            stats["제외: 서울·경기·인천 밖"] += 1
            continue

        name = base_name(str(row["역사명"]))
        lng, lat = to_float(row["역경도"]), to_float(row["역위도"])
        if lng is None or lat is None or not coordinate_matches(region, lng, lat):
            stats["제외: 좌표가 주소와 맞지 않음"] += 1
            mismatched.append((name, line, address, row["역위도"], row["역경도"]))
            continue

        key = (name, line)
        station = {
            "name": name, "line": line, "region": region,
            "longitude": lng, "latitude": lat, "source_code": str(row["역번호"] or "").strip(),
        }
        if key not in stations:
            stations[key] = station
            continue

        kept = stations[key]
        gap = distance_meters((kept["longitude"], kept["latitude"]), (lng, lat))
        if gap > SAME_STATION_METERS or kept["region"] != region:
            raise ValueError(f"같은 이름·노선인데 다른 곳에 있는 역입니다: {name} {line} ({gap:,.0f}m)")
        # 먼저 나온 행을 남긴다: 같은 역 안 승강장 차이라 어느 좌표든 결과가 같다
        stats["합침: 같은 역·노선 중복"] += 1

    for (name, line), source_line in added_lines.items():
        if (name, line) in stations:
            continue  # 원본에 생겼으면 원본을 쓴다
        source = stations.get((name, source_line))
        if source is None:
            raise ValueError(f"보충할 역의 좌표를 빌려올 행이 없습니다: {name} {source_line}")
        stations[(name, line)] = {**source, "line": line, "source_code": ""}
        stats["보충: 원본에 빠진 노선"] += 1

    result = sorted(stations.values(), key=lambda s: (s["name"], s["line"]))
    return result, stats, mismatched


def write_csv(path, stations):
    with open(path, "w", encoding="utf-8", newline="") as dst:
        writer = csv.writer(dst)
        writer.writerow(["name", "line", "region", "longitude", "latitude", "source_code"])
        for s in stations:
            writer.writerow([
                s["name"], s["line"], s["region"],
                f"{s['longitude']:.7f}", f"{s['latitude']:.7f}", s["source_code"],
            ])


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--input", required=True, help="원본 xlsx")
    parser.add_argument("--output", required=True, help="정제 CSV (UTF-8)")
    args = parser.parse_args()

    stations, stats, mismatched = normalize(read_rows(args.input))
    write_csv(args.output, stations)

    for label, count in stats.items():
        print(f"{label}: {count:,}")
    print(f"정제 결과: {len(stations):,}개 (역·노선 기준)")
    for line, count in sorted(collections.Counter(s["line"] for s in stations).items()):
        print(f"  {line}: {count}")
    for name, line, address, lat, lng in mismatched:
        print(f"  [좌표 불일치로 제외] {name} {line} / 주소 {address} / 좌표 ({lat}, {lng})")


if __name__ == "__main__":
    sys.exit(main())
