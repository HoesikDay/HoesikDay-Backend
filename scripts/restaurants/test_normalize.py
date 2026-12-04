"""
normalize.py 테스트

실행 (프로젝트 루트에서, requirements.txt 설치 후)
  python -m unittest discover -s scripts/restaurants -v
pytest가 있으면 `pytest scripts/restaurants`로도 실행된다.
"""

import contextlib
import csv
import io
import os
import sys
import tempfile
import unittest
from unittest import mock

import normalize as n


def classify(name, business_type="기타"):
    """정제 스크립트와 같은 순서로 판정한다: 제외면 None, 아니면 카테고리"""
    key = n.match_key(name)
    return None if n.is_excluded(business_type, key) else n.categorize(business_type, key)


class MatchKeyTest(unittest.TestCase):

    def test_단어_사이에_걸치는_키워드는_걸리지_않는다(self):
        # 공백을 지우면 "식당 구의" → '당구'(당구장 제외), "코리아 구파발" → '아구'(해산물)가 생긴다
        self.assertNotIn("당구", n.match_key("한마음정육식당 구의강변점"))
        self.assertNotIn("아구", n.match_key("아웃백스테이크하우스코리아 구파발점"))

    def test_기호도_단어_구분으로_본다(self):
        self.assertEqual(n.match_key("르 바(Le Bar)"), " 르 바 le bar ")

    def test_앞뒤_공백을_넣은_키워드는_단어_하나와_정확히_일치할_때만_걸린다(self):
        self.assertIn(" 바 ", n.match_key("르 바(Le Bar)"))
        self.assertNotIn(" 바 ", n.match_key("바다향"))


class ExclusionTest(unittest.TestCase):

    def test_회식에_맞지_않는_업태는_제외한다(self):
        for business_type in ["까페", "분식", "패스트푸드", ""]:
            with self.subTest(business_type=business_type):
                self.assertIsNone(classify("어떤가게", business_type))

    def test_회식에_맞지_않는_이름_키워드는_제외한다(self):
        for name in ["스타벅스 강남점", "폴 바셋 강남구청역점", "빵공장", "자연도소금빵&자연도가"]:
            with self.subTest(name=name):
                self.assertIsNone(classify(name, "한식"))

    def test_한_글자_키워드로_가게_이름_일부가_걸리지_않는다(self):
        # '빵' 대신 '빵집', '소금빵' 같은 구체적인 단어만 제외 키워드로 쓴다
        self.assertEqual(classify("대빵가우육면", "경양식"), "WESTERN")

    def test_약한_제외_키워드는_다른_카테고리_키워드가_없을_때만_제외한다(self):
        self.assertIsNone(classify("샐러드식당 관악봉천점"))
        self.assertIsNone(classify("백조다방"))
        self.assertEqual(classify("스테이크&샐러드전문점 파파그릴", "경양식"), "WESTERN")
        self.assertEqual(classify("쌍문동맥주다방"), "PUB")


class CategoryTest(unittest.TestCase):

    def test_호프_펍을_가장_먼저_본다(self):
        self.assertEqual(classify("참참치킨"), "PUB")             # 참치(일식)보다 치킨
        self.assertEqual(classify("훌랄라 참숯바베큐치킨"), "PUB")  # 바베큐(고기)보다 치킨
        self.assertEqual(classify("벌교꼬막포차"), "PUB")          # 꼬막(해산물)보다 포차

    def test_해산물을_고기보다_먼저_본다(self):
        self.assertEqual(classify("장어구이 전문"), "SEAFOOD")
        self.assertEqual(classify("생선구이"), "SEAFOOD")

    def test_이름_키워드가_원래_업태보다_우선한다(self):
        self.assertEqual(classify("장성(長城)양갈비", "일식"), "MEAT")
        self.assertEqual(classify("영덕횟집", "한식"), "SEAFOOD")

    def test_이름_키워드가_없으면_원래_업태로_정한다(self):
        self.assertEqual(classify("행복한집", "중국식"), "CHINESE")
        self.assertEqual(classify("행복한집", "호프/통닭"), "PUB")

    def test_이름_키워드도_업태_규칙도_없으면_기타다(self):
        self.assertEqual(classify("행복한집", "기타"), "ETC")


class CleanNameTest(unittest.TestCase):

    def test_법인_행정_표기를_지운다(self):
        cases = {
            "(주)이문면옥 광화문": "이문면옥 광화문",
            "( 주 )이문면옥": "이문면옥",
            "㈜이문면옥": "이문면옥",
            "주식회사 을지맥옥 광화문점": "을지맥옥 광화문점",
            "위워크코리아 유한회사 위워크 광화문": "위워크코리아 위워크 광화문",
            "하이디라오코리아(유)가산지점": "하이디라오코리아 가산지점",
            "경복궁학교 사회적협동조합": "경복궁학교",
            "파이하우스(한시적)": "파이하우스",
        }
        for name, expected in cases.items():
            with self.subTest(name=name):
                self.assertEqual(n.clean_name(name), expected)

    def test_지점명_괄호는_남긴다(self):
        self.assertEqual(n.clean_name("육회자매집(본점)"), "육회자매집(본점)")

    def test_지우고_나서_비면_원래_이름을_쓴다(self):
        self.assertEqual(n.clean_name("주식회사"), "주식회사")


class CoordinateTest(unittest.TestCase):

    def test_원본_좌표를_경도_위도로_바꾼다(self):
        # 서울특별시 강남구 테헤란로 152 (강남파이낸스센터)
        lng, lat = n.to_wgs84("203169.223", "444178.357")
        self.assertAlmostEqual(lng, 127.0366288, places=6)
        self.assertAlmostEqual(lat, 37.4998101, places=6)

    def test_좌표가_없거나_숫자가_아니면_None이다(self):
        self.assertIsNone(n.to_wgs84("", ""))
        self.assertIsNone(n.to_wgs84("abc", "444178.357"))

    def test_서울_밖이면_None이다(self):
        self.assertIsNone(n.to_wgs84("0", "0"))
        self.assertIsNone(n.to_wgs84("383000", "184000"))  # 부산 근처


class MainTest(unittest.TestCase):
    """원본(CP949) → 정제 CSV 전체 흐름"""

    RAW_HEADER = ["관리번호", "영업상태명", "사업장명", "업태구분명", "도로명주소", "좌표정보(X)", "좌표정보(Y)"]

    def test_영업_중이고_서울_안이며_회식에_맞는_가게만_정제해서_쓴다(self):
        raw_rows = [
            ["A-1", "영업/정상", "(주)이문면옥 광화문", "냉면집", "서울특별시 강남구 테헤란로 152", "203169.223", "444178.357"],
            ["A-2", "폐업", "폐업한가게", "한식", "", "203169.223", "444178.357"],
            ["A-3", "영업/정상", "좌표없는가게", "한식", "", "", ""],
            ["A-4", "영업/정상", "스타벅스 역삼점", "기타", "", "203169.223", "444178.357"],
            ["A-5", "영업/정상", "도로명없는호프", "호프/통닭", "", "203016.184", "444168.206"],
        ]
        with tempfile.TemporaryDirectory() as tmp:
            src = os.path.join(tmp, "raw.csv")
            dst = os.path.join(tmp, "out.csv")
            with open(src, "w", encoding="cp949", newline="") as f:
                writer = csv.writer(f)
                writer.writerow(self.RAW_HEADER)
                writer.writerows(raw_rows)

            stdout = io.StringIO()
            with mock.patch.object(sys, "argv", ["normalize.py", "--input", src, "--output", dst]), \
                    contextlib.redirect_stdout(stdout):
                n.main()

            with open(dst, encoding="utf-8", newline="") as f:
                rows = list(csv.reader(f))

        self.assertEqual(rows, [
            ["license_no", "name", "category", "road_address", "longitude", "latitude"],
            ["A-1", "이문면옥 광화문", "KOREAN", "서울특별시 강남구 테헤란로 152", "127.0366288", "37.4998101"],
            ["A-5", "도로명없는호프", "PUB", "", "127.0348980", "37.4997191"],
        ])
        self.assertIn("정제 결과: 2", stdout.getvalue())


if __name__ == "__main__":
    unittest.main()
