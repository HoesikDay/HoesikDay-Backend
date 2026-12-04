"""
전국 도시철도역사정보(xlsx)를 수도권 지하철역 CSV로 정제한다.
원본: 공공데이터포털 전국도시철도역사정보표준데이터 (전체_도시철도역사정보_YYYYMMDD.xlsx)

처리 순서
  1. 노선명을 사람들이 부르는 이름으로 바꾼다 (경부선·경인선 → 1호선 등).
     경원선은 구간마다 다니는 노선이 달라 용산~왕십리는 경의중앙선, 청량리부터는 1호선으로 나눈다.
     수도권 밖 도시철도(부산·대구·광주·대전 등)와 자기부상철도는 제외한다.
     표에 없는 노선명이 나오면 조용히 버리지 않고 멈춘다 (새 노선을 놓치지 않기 위해)
  2. 역사 도로명주소의 시·도로 지역(서울/경기/인천)을 정하고, 그 밖의 역은 제외한다
     (1호선 충남 구간, 경춘선 강원 구간)
  3. 좌표가 주소와 맞지 않는 행은 제외한다 (예: 서울 주소인데 경북 좌표)
  4. 역 이름에서 괄호 부제와 끝의 "역"을 떼어 기본 이름으로 맞춘다
     ("청량리(서울시립대입구)", "청량리역" → "청량리")
  5. 같은 (기본 이름, 노선)이 여러 행이면 하나로 합친다
     (경원선 청량리 + 1호선 청량리 → 1호선 청량리, 중복 행 제거)
  6. 같은 노선에서 역번호가 같은데 이름이 다른 행은 한 역으로 합치고, 괄호 없는 이름을 남긴다
     (7호선 "이수"와 "총신대입구(이수)" → "이수")
  7. 원본 오류를 수정 표(FIXES)대로 고친다: 빠진 노선 보충(2호선 까치산), 다른 역 좌표가 들어간 역의
     좌표를 같은 역사의 다른 노선에서 빌려오기(4호선 이촌), 고칠 수 없는 역 제외(5호선 마곡)
  8. 같은 노선에서 이름이 다른 두 역이 100m 안에 있으면 멈춘다 (다른 역 좌표가 잘못 들어간 경우)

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
from dataclasses import dataclass, field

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

# 원본 노선 하나에 운행 노선이 둘인 경우: 원본 노선명 → {역 기본 이름: 표시 노선명}
#   경원선(법정 노선)의 용산~왕십리 구간은 경의중앙선이 다니고, 청량리부터 1호선이 다닌다
LINE_BY_STATION = {
    "경원선": {name: "경의중앙선" for name in ("용산", "이촌", "서빙고", "한남", "옥수", "응봉", "왕십리")},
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

# 같은 노선에서 이름이 다른 두 역이 이보다 가까우면 한쪽에 다른 역 좌표가 들어간 것으로 본다
# (실제 가장 가까운 역 사이도 수백 m 떨어져 있다)
DIFFERENT_STATION_MIN_METERS = 100


@dataclass(frozen=True)
class Fixes:
    """
    원본 오류 수정 표. 키는 모두 (역 기본 이름, 표시 노선명)

    added_lines: 원본에 빠진 노선 → 좌표를 빌려올 같은 역사의 노선
    borrowed_coordinates: 좌표가 틀린 역 → 좌표를 빌려올 같은 역사의 노선
    excluded: 좌표가 틀렸는데 빌려올 노선도 없어 뺄 역 → 이유
    """
    added_lines: dict = field(default_factory=dict)
    borrowed_coordinates: dict = field(default_factory=dict)
    excluded: dict = field(default_factory=dict)


FIXES = Fixes(
    # 까치산: 2호선 신정지선 종점인데 원본에는 5호선만 있다 (서울교통공사 역간거리 CSV에는 2호선 까치산이 있음)
    added_lines={("까치산", "2호선"): "5호선"},
    # 이촌(4호선): 원본 좌표가 신용산역 좌표와 같다 (14m). 같은 역사인 경의중앙선 이촌 좌표를 쓴다
    borrowed_coordinates={("이촌", "4호선"): "경의중앙선"},
    # 마곡(5호선): 원본 좌표가 발산역 좌표와 같다 (7m). 마곡을 지나는 다른 노선이 없어 뺀다
    excluded={("마곡", "5호선"): "원본 좌표가 발산역 좌표와 같음"},
)

PARENS = re.compile(r"\(.*?\)")
SPACES = re.compile(r"\s+")


class UnknownLineError(ValueError):
    pass


def display_line(raw, station_name=None):
    """
    원본 노선명 → 표시 노선명. 제외할 노선이면 None, 모르는 노선이면 UnknownLineError.
    station_name(역 기본 이름)을 주면 구간마다 노선이 다른 원본 노선(경원선)을 역에 맞게 나눈다.
    """
    name = SPACES.sub(" ", raw).strip()
    if name in LINE_NAMES:
        return LINE_BY_STATION.get(name, {}).get(station_name, LINE_NAMES[name])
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


def normalize(rows, fixes=FIXES):
    """
    원본 행 → (정제된 역 목록, 통계, 빼낸 행 [(이름, 노선, 이유)])
    fixes: 원본 오류 수정 표. 기본값은 FIXES (테스트에서 규칙을 바꿔 넣을 수 있게 인자로 받는다)
    정제된 역은 (name, line) 순으로 정렬해 돌려준다 (같은 입력이면 같은 출력)
    """
    stats = collections.Counter()
    dropped = []
    stations = {}

    for row in rows:
        stats["원본"] += 1
        name = base_name(str(row["역사명"]))
        line = display_line(str(row["노선명"]), name)
        if line is None:
            stats["제외: 수도권 밖 노선·자기부상철도"] += 1
            continue

        address = SPACES.sub(" ", str(row["역사도로명주소"] or "")).strip()
        region = region_of(address)
        if region is None:
            stats["제외: 서울·경기·인천 밖"] += 1
            continue

        if (name, line) in fixes.excluded:
            stats["제외: 수정 표의 좌표 오류"] += 1
            dropped.append((name, line, fixes.excluded[(name, line)]))
            continue

        lng, lat = to_float(row["역경도"]), to_float(row["역위도"])
        if lng is None or lat is None or not coordinate_matches(region, lng, lat):
            stats["제외: 좌표가 주소와 맞지 않음"] += 1
            dropped.append((name, line, f"주소 {address} / 좌표 ({row['역위도']}, {row['역경도']})"))
            continue

        key = (name, line)
        station = {
            "name": name, "line": line, "region": region,
            "longitude": lng, "latitude": lat, "source_code": str(row["역번호"] or "").strip(),
            "raw_name": SPACES.sub(" ", str(row["역사명"])).strip(),
        }
        if key not in stations:
            stations[key] = station
            continue

        check_same_station(stations[key], station)
        # 먼저 나온 행을 남긴다: 같은 역 안 승강장 차이라 어느 좌표든 결과가 같다
        stats["합침: 같은 역·노선 중복"] += 1

    stats["합침: 역번호가 같은 다른 이름"] += merge_same_code(stations)
    apply_fixes(stations, fixes, stats)
    check_distinct_stations(stations)

    result = sorted(stations.values(), key=lambda s: (s["name"], s["line"]))
    for station in result:
        del station["raw_name"]
    return result, stats, dropped


def check_same_station(kept, other):
    """한 역으로 합칠 두 행이 정말 같은 역인지 (지역이 같고 가까운지)"""
    gap = distance_meters((kept["longitude"], kept["latitude"]), (other["longitude"], other["latitude"]))
    if gap > SAME_STATION_METERS or kept["region"] != other["region"]:
        raise ValueError(
            f"같은 역으로 합칠 수 없습니다 (다른 곳에 있음): {kept['raw_name']} / {other['raw_name']} {kept['line']} ({gap:,.0f}m)")


def merge_same_code(stations):
    """
    같은 노선에서 역번호가 같은데 기본 이름이 다른 역을 하나로 합치고, 합친 수를 돌려준다.
    남길 이름: 원본 이름에 괄호가 없는 쪽 ("이수"와 "총신대입구(이수)" → "이수").
    어느 쪽을 남길지 정할 수 없으면 멈춘다.
    """
    by_code = collections.defaultdict(list)
    for key, station in stations.items():
        if station["source_code"]:
            by_code[(station["source_code"], station["line"])].append(key)

    merged = 0
    for (code, line), keys in by_code.items():
        if len(keys) < 2:
            continue
        group = [stations[key] for key in keys]
        plain = [s for s in group if not PARENS.search(s["raw_name"])]
        if len(plain) != 1:
            names = ", ".join(s["raw_name"] for s in group)
            raise ValueError(f"{line} 역번호 {code}에 이름이 다른 역이 여럿인데 남길 이름을 정할 수 없습니다: {names}")
        for station in group:
            check_same_station(plain[0], station)
            if station is not plain[0]:
                del stations[(station["name"], line)]
                merged += 1
    return merged


def apply_fixes(stations, fixes, stats):
    """수정 표대로 빠진 노선을 보충하고, 틀린 좌표를 같은 역사의 다른 노선 좌표로 바꾼다"""
    for (name, line), source_line in fixes.added_lines.items():
        if (name, line) in stations:
            continue  # 원본에 생겼으면 원본을 쓴다
        source = stations.get((name, source_line))
        if source is None:
            raise ValueError(f"보충할 역의 좌표를 빌려올 행이 없습니다: {name} {source_line}")
        stations[(name, line)] = {**source, "line": line, "source_code": ""}
        stats["보충: 원본에 빠진 노선"] += 1

    for (name, line), source_line in fixes.borrowed_coordinates.items():
        target, source = stations.get((name, line)), stations.get((name, source_line))
        if target is None:
            continue  # 고칠 역이 원본에 없으면 할 일이 없다
        if source is None:
            raise ValueError(f"좌표를 빌려올 역이 없습니다: {name} {line} ← {source_line}")
        target["longitude"], target["latitude"] = source["longitude"], source["latitude"]
        stats["수정: 같은 역사의 다른 노선 좌표 사용"] += 1


def check_distinct_stations(stations):
    """같은 노선에서 이름이 다른 두 역이 너무 가까우면 멈춘다 (한쪽에 다른 역 좌표가 들어간 경우)"""
    by_line = collections.defaultdict(list)
    for station in stations.values():
        by_line[station["line"]].append(station)
    for line, group in by_line.items():
        for i, a in enumerate(group):
            for b in group[i + 1:]:
                gap = distance_meters((a["longitude"], a["latitude"]), (b["longitude"], b["latitude"]))
                if gap < DIFFERENT_STATION_MIN_METERS:
                    raise ValueError(
                        f"{line}의 다른 역 {a['name']}, {b['name']}이 {gap:,.0f}m 거리입니다. "
                        "한쪽에 다른 역 좌표가 들어갔는지 확인하고 FIXES에 추가하세요")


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

    stations, stats, dropped = normalize(read_rows(args.input))
    write_csv(args.output, stations)

    for label, count in stats.items():
        print(f"{label}: {count:,}")
    print(f"정제 결과: {len(stations):,}개 (역·노선 기준)")
    for line, count in sorted(collections.Counter(s["line"] for s in stations).items()):
        print(f"  {line}: {count}")
    for name, line, reason in dropped:
        print(f"  [좌표 오류로 제외] {name} {line}: {reason}")


if __name__ == "__main__":
    sys.exit(main())
