"""
서울 일반음식점 데이터(식품_일반음식점_서울특별시.csv, CP949)를 회식 장소용 음식점 CSV로 정제한다.
원본: 공공데이터포털 https://www.data.go.kr/data/15096283/standard.do

처리 순서
  1. 영업 중인 가게만 남긴다 (영업상태명 = 영업/정상)
  2. 좌표가 없거나 변환 결과가 서울 범위를 벗어나면 제외한다
  3. 회식에 맞지 않는 곳을 제외한다 (업태 → 가게 이름 키워드)
  4. 카테고리를 정한다 (가게 이름 키워드 → 원래 업태)
  5. 가게 이름에서 법인·행정 표기((주), 주식회사, (유), 유한회사, 협동조합, (한시적) 등)를 지운다
     (지운 결과가 비면 원래 이름을 쓴다)

출력 컬럼 (UTF-8)
  license_no, name, category, road_address, longitude, latitude
  - category는 RestaurantCategory enum 이름(MEAT, KOREAN, ...)
  - road_address는 도로명 주소, 없으면 빈 값

실행
  python normalize.py --input <원본 CSV> --output <정제 CSV>
"""

import argparse
import collections
import csv
import re
import sys

from pyproj import Transformer

# 원본 좌표계: EPSG:5174 (Korean 1985 / Modified Central Belt) → WGS84 (EPSG:4326)
# always_xy=True: 입력·출력 모두 (x, y) = (경도, 위도) 순서로 고정한다
TRANSFORMER = Transformer.from_crs("EPSG:5174", "EPSG:4326", always_xy=True)

# 서울 대략 범위. 좌표가 잘못 입력된 행(다른 지역, 0 근처 값)을 걸러낸다
SEOUL_LNG = (126.76, 127.19)
SEOUL_LAT = (37.41, 37.72)

# ---------------------------------------------------------------------------
# 제외 규칙
# ---------------------------------------------------------------------------

# 업태만 보고 제외: 카페·디저트, 분식·간편식, 이동식·출장
EXCLUDED_BUSINESS_TYPES = {
    "까페", "커피숍", "전통찻집", "키즈카페", "라이브카페",
    "분식", "김밥(도시락)", "패스트푸드",
    "푸드트럭", "이동조리", "출장조리",
    "",
}

# 가게 이름(match_key 적용 후)에 들어 있으면 제외. 앞뒤 공백을 넣은 키워드(" 바 ")는 단어 하나와 정확히 일치할 때만 걸린다
EXCLUDED_NAME_KEYWORDS = [
    # 카페·디저트
    "카페", "까페", "커피", "coffee", "cafe", "café", "베이커리", "bakery", "제과", "빵집", "빵공장", "소금빵", "식빵", "브레드",
    "디저트", "dessert", "케이크", "케익", "cake", "마카롱", "도넛", "도너츠", "와플", "크로플",
    "아이스크림", "젤라또", "젤라토", "빙수", "설빙", "버블티", "밀크티", "생과일", "주스", "쥬스",
    "스타벅스", "투썸", "이디야", "메가엠지씨", "메가커피", "컴포즈", "빽다방", "커피빈", "폴바셋",
    "폴 바셋", "할리스", "파스쿠찌", "엔제리너스", "탐앤탐스", "바나프레소", "더벤티", "매머드", "공차",
    "배스킨", "던킨", "파리바게", "뚜레쥬르", "쥬씨", "요거트", "요아정", "탕후루",
    "베이글", "bagel", "베이킹", "baking", "곤트란",
    # 분식·간편식
    "분식", "김밥", "떡볶이", "떡볶기", "토스트", "샌드위치", "도시락", "컵밥", "주먹밥", "핫도그",
    "버거", "burger", "맥도날드", "롯데리아", "맘스터치", "케이에프씨", "kfc", "서브웨이", "subway",
    "퀴즈노스", "본죽", "죽이야기", "편의점", "반찬", "닭강정", "케이터링", "catering",
    # 영화관·구내식당·기타 시설
    "cgv", "메가박스", "롯데시네마", "영화관",
    "구내식당", "사내식당", "직원식당", "학생식당", "교직원식당", "급식", "기숙사",
    "웨딩", "wedding", "컨벤션", "예식", "파티룸", "키즈", "pc방", "피시방", "노래방", "노래연습장", "볼링", "당구장",
    "스크린골프", "골프", "찜질", "사우나",
]

# 이름에 카테고리 키워드가 함께 없을 때만 제외
#   "샐러드식당" → 제외, "스테이크&샐러드 파파그릴" → 양식 / "백조다방" → 제외, "쌍문동맥주다방" → 호프/펍
SOFT_EXCLUDED_NAME_KEYWORDS = ["샐러드", "salad", "포케", "poke", "다방"]

# ---------------------------------------------------------------------------
# 카테고리 규칙: 이름 키워드를 위에서부터 차례로 보고, 처음 맞는 카테고리로 정한다.
# 순서가 곧 우선순위다.
#   - 호프/펍을 가장 먼저 본다: "참숯바베큐치킨" → 호프/펍(고기 아님), "참참치킨" → 호프/펍(참치 아님),
#     "꼬막포차" → 호프/펍(해산물 아님)
#   - 해산물을 고기보다 먼저 본다: "장어구이", "생선구이" → 해산물
# 업태는 실제와 다른 경우가 많아서(같은 "짝태앤노가리"가 가게마다 한식·호프/통닭·기타로 등록됨),
# 이름만 봐도 종류가 분명한 키워드는 여기 넣어 업태보다 먼저 보게 한다 (#30).
#   - 골뱅이·닭발·꼬치는 술집과 식사 가게가 섞여 있어 넣지 않고 업태를 따른다 (사용자 결정)
#   - "화로"(도로 이름 "양화로"), "중식"("궁중식당", "대중식당")은 다른 단어에 잘못 걸려 넣지 않는다
# ---------------------------------------------------------------------------
CATEGORY_NAME_KEYWORDS = [
    ("PUB", [
        "호프", "hof", "맥주", "비어", "beer", "펍", "pub", "포차", "포장마차", "주점", "술집", "치킨",
        "chicken", "통닭", "와인바", "wine bar", "칵테일", "cocktail", "하이볼", "막걸리", "전집", "선술",
        "bhc", "비에이치씨", "교촌", "bbq", "굽네", "처갓집", "호식이",
        "혼술", " 바 ", " bar ", "라운지바",
        # 술안주·술집 이름 (#30)
        "노가리", "짝태", "먹태", "주막", "술상", "한잔", "양조장", "야장",
        "위스키", "whisky", "whiskey", "탭룸", "taproom", "브루어리", "brewery", "brewing",
    ]),
    ("JAPANESE", [
        "이자카야", "이자까야", "izakaya", "스시", "sushi", "초밥", "오마카세", "사시미", "라멘", "라맨",
        "우동", "소바", "돈까스", "돈가스", "카츠", "텐동", "규동", "야키토리", "야끼토리", "쿠시",
        "로바다", "오뎅", "사케", "일식", "참치", "야끼니꾸", "야키니쿠", "타코야끼", "타코야키",
        "돈부리", "멘야", "오코노미", "데판야", "텐푸라", "스키야키", "카레",
    ]),
    ("SEAFOOD", [
        "횟집", "회센터", "활어", "수산", "해물", "해산물", "조개", "대게", "킹크랩", "랍스터", "랍스타",
        "아구", "아귀", "생선", "장어", "꼼장어", "곰장어", "굴국밥", "굴찜", "문어", "낙지", "쭈꾸미", "주꾸미",
        "오징어", "전복", "꼬막", "새우", "복어", "복집", "매운탕", "코다리", "게장", "꽃게", "어시장",
        "물회", "대구탕", "홍어", "과메기", "선어",
    ]),
    ("MEAT", [
        "고기", "갈비", "삼겹", "숯불", "한우", "정육", "목살", "돼지", "소고기", "차돌", "등심", "우대",
        "곱창", "막창", "대창", "양대창", "생갈비", "양갈비", "바베큐", "구이", "육회", "우설", "오리구이", "오리고기",
        "훈제오리", "오리백숙", "오리주물럭", "흑돼지",
        "오겹", "한돈", "이베리코", "항정", "갈매기살", "껍데기", "특수부위",
    ]),
    ("CHINESE", [
        "중화", "중국", "반점", "짬뽕", "짜장", "자장", "마라", "훠궈", "양꼬치", "딤섬", "차이나",
        "china", "홍콩", "샤오롱", "탕수육",
        "북경", "꿔바로우", "마파두부",
    ]),
    ("WESTERN", [
        "파스타", "pasta", "피자", "pizza", "스테이크", "steak", "비스트로", "bistro", "트라토리아",
        "trattoria", "오스테리아", "osteria", "이탈리", "프렌치", "french", "브런치", "brunch", "그릴",
        "grill", "레스토랑", "restaurant", "다이닝", "dining", "키친", "kitchen", "와인", "wine",
        # 멕시칸은 별도 카테고리가 없어 양식으로 본다 (타코야끼는 위 일식에서 먼저 걸린다)
        "타코", "taco", "멕시칸", "멕시코", "부리또", "브리또", "burrito",
        "피제리아", "pizzeria", "뇨끼", "리조또", "타파스", "빠에야", "스페인",
    ]),
    ("KOREAN", [
        "국밥", "해장국", "백반", "한식", "찌개", "감자탕", "보쌈", "족발", "냉면", "칼국수", "국수",
        "설렁탕", "곰탕", "순대", "삼계탕", "비빔밥", "한정식", "쌈밥", "두부", "닭한마리", "전골",
        "추어탕", "육개장", "닭갈비", "찜닭", "밥상", "샤브",
        "김치찜", "면옥", "수제비", "닭볶음탕", "기사식당", "밥집", "보리밥", "청국장", "해장", "솥밥", "제육",
        "누룽지", "백숙",
    ]),
]

# 이름 키워드로 정하지 못하면 원래 업태로 정한다. 여기 없는 업태는 ETC
CATEGORY_BY_BUSINESS_TYPE = {
    "한식": "KOREAN",
    "냉면집": "KOREAN",
    "탕류(보신용)": "KOREAN",
    "식육(숯불구이)": "MEAT",
    "횟집": "SEAFOOD",
    "복어취급": "SEAFOOD",
    "일식": "JAPANESE",
    "중국식": "CHINESE",
    "경양식": "WESTERN",
    "패밀리레스트랑": "WESTERN",
    "호프/통닭": "PUB",
    "통닭(치킨)": "PUB",
    "정종/대포집/소주방": "PUB",
    "감성주점": "PUB",
}

CATEGORY_LABELS = {
    "MEAT": "고기/구이", "KOREAN": "한식", "CHINESE": "중식", "JAPANESE": "일식/이자카야",
    "WESTERN": "양식", "PUB": "호프/펍", "SEAFOOD": "해산물", "ETC": "기타",
}

# 이름에서 지울 법인·행정 표기: 화면에는 음식점 이름만 보여야 한다
#   괄호형: (주) (유) (사) (재) (합) (한시적) — 괄호 안 공백 허용
#   단어형: 주식회사, 유한(책임)회사, 합자·합명회사, 사단·재단법인, 농업회사법인, 영농조합법인, (사회적)협동조합
#   기호형: ㈜ ㈔ ㈕
# 지점명 "(강남점)" 같은 괄호는 지점 구분에 필요하므로 지우지 않는다
CORP_PATTERN = re.compile(
    r"\(\s*(?:주|유|사|재|합|한시적)\s*\)"
    r"|㈜|㈔|㈕"
    r"|주식회사|유한책임회사|유한회사|합자회사|합명회사|사단법인|재단법인|농업회사법인|영농조합법인"
    r"|(?:사회적)?협동조합"
)
EMPTY_PARENS = re.compile(r"\(\s*\)")
SPACES = re.compile(r"\s+")
# 키워드 비교 때 단어 구분으로 보는 문자: 공백과 기호 (한글·영문·숫자 외 전부)
SEPARATORS = re.compile(r"[^0-9a-z가-힣]+")


def match_key(name):
    """
    키워드 비교용: 소문자로 바꾸고 공백·기호를 공백 하나로 바꾼다.
    공백을 아예 지우면 단어 경계를 넘어 잘못 걸린다 ("정육식당 구의점" → '당구', "코리아 구파발" → '아구').
    """
    return " " + SEPARATORS.sub(" ", name.lower()).strip() + " "


def clean_name(name):
    cleaned = EMPTY_PARENS.sub(" ", CORP_PATTERN.sub(" ", name))
    # 표기를 지우고 남은 앞뒤 구분 기호 정리: "경복궁 , " → "경복궁"
    cleaned = SPACES.sub(" ", cleaned).strip(" ,./&-_")
    return cleaned if cleaned else name.strip()


def is_excluded(business_type, key):
    if business_type in EXCLUDED_BUSINESS_TYPES:
        return True
    if any(keyword in key for keyword in EXCLUDED_NAME_KEYWORDS):
        return True
    return any(keyword in key for keyword in SOFT_EXCLUDED_NAME_KEYWORDS) and category_by_name(key) is None


def category_by_name(key):
    """이름 키워드로 정한 카테고리, 맞는 키워드가 없으면 None"""
    for category, keywords in CATEGORY_NAME_KEYWORDS:
        if any(keyword in key for keyword in keywords):
            return category
    return None


def categorize(business_type, key):
    return category_by_name(key) or CATEGORY_BY_BUSINESS_TYPE.get(business_type, "ETC")


def to_wgs84(x, y):
    """원본 좌표 문자열 → (경도, 위도). 값이 없거나 서울 밖이면 None"""
    try:
        lng, lat = TRANSFORMER.transform(float(x), float(y))
    except ValueError:
        return None
    if not (SEOUL_LNG[0] <= lng <= SEOUL_LNG[1] and SEOUL_LAT[0] <= lat <= SEOUL_LAT[1]):
        return None
    return lng, lat


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--input", required=True, help="원본 CSV (CP949)")
    parser.add_argument("--output", required=True, help="정제 CSV (UTF-8)")
    args = parser.parse_args()

    stats = collections.Counter()
    categories = collections.Counter()

    with open(args.input, encoding="cp949", errors="replace", newline="") as src, \
            open(args.output, "w", encoding="utf-8", newline="") as dst:
        writer = csv.writer(dst)
        writer.writerow(["license_no", "name", "category", "road_address", "longitude", "latitude"])

        for row in csv.DictReader(src):
            stats["원본"] += 1
            if row["영업상태명"] != "영업/정상":
                stats["제외: 영업 중 아님"] += 1
                continue

            coordinate = to_wgs84(row["좌표정보(X)"].strip(), row["좌표정보(Y)"].strip())
            if coordinate is None:
                stats["제외: 좌표 없음/서울 밖"] += 1
                continue

            original_name = row["사업장명"].strip()
            business_type = row["업태구분명"].strip()
            key = match_key(original_name)
            if is_excluded(business_type, key):
                stats["제외: 회식에 맞지 않음"] += 1
                continue

            category = categorize(business_type, key)
            categories[category] += 1
            lng, lat = coordinate
            writer.writerow([
                row["관리번호"].strip(),
                clean_name(original_name),
                category,
                row["도로명주소"].strip(),
                f"{lng:.7f}",
                f"{lat:.7f}",
            ])

    total = sum(categories.values())
    for label, count in stats.items():
        print(f"{label}: {count:,}")
    print(f"정제 결과: {total:,}")
    for category, count in categories.most_common():
        print(f"  {CATEGORY_LABELS[category]} ({category}): {count:,}")


if __name__ == "__main__":
    sys.exit(main())
