"""
normalize.py 테스트

실행 (프로젝트 루트에서, requirements.txt 설치 후)
  python -m unittest discover -s scripts/stations -v
pytest가 있으면 `pytest scripts/stations`로도 실행된다.
"""

import contextlib
import csv
import io
import os
import sys
import tempfile
import unittest
from unittest import mock

from openpyxl import Workbook

import normalize as n

HEADER = ["역번호", "역사명", "노선번호", "노선명", "역위도", "역경도", "역사도로명주소"]


def row(name, line, lat, lng, address="서울특별시 중구 세종대로 지하 101", code="0150"):
    return {"역번호": code, "역사명": name, "노선번호": "X", "노선명": line,
            "역위도": lat, "역경도": lng, "역사도로명주소": address}


class DisplayLineTest(unittest.TestCase):

    def test_한국철도공사_법정_노선명을_부르는_이름으로_바꾼다(self):
        self.assertEqual(n.display_line("경부선"), "1호선")
        self.assertEqual(n.display_line("안산과천선"), "4호선")
        self.assertEqual(n.display_line("수인선"), "수인분당선")
        self.assertEqual(n.display_line("인천국제공항선"), "공항철도")

    def test_노선명_안의_공백이_달라도_같은_노선으로_본다(self):
        # 원본에 "수도권  도시철도 9호선"처럼 공백이 두 칸인 행이 있다
        self.assertEqual(n.display_line("수도권  도시철도 9호선"), "9호선")

    def test_수도권_밖_노선과_자기부상철도는_제외한다(self):
        self.assertIsNone(n.display_line("부산 도시철도 1호선"))
        self.assertIsNone(n.display_line("대구 도시철도 2호선"))
        self.assertIsNone(n.display_line("광주도시철도 1호선"))
        self.assertIsNone(n.display_line("자기부상철도"))

    def test_표에_없는_노선은_조용히_버리지_않고_멈춘다(self):
        with self.assertRaises(n.UnknownLineError):
            n.display_line("GTX-A")


class RegionTest(unittest.TestCase):

    def test_시도_표기가_달라도_같은_지역이다(self):
        self.assertEqual(n.region_of("서울특별시 강남구 강남대로 지하 396"), "SEOUL")
        self.assertEqual(n.region_of("서울시 서초구 남부순환로 지하 2585"), "SEOUL")
        self.assertEqual(n.region_of("인천시 남구 주안로 95-19"), "INCHEON")
        self.assertEqual(n.region_of("경기도 성남시 분당구 판교역로 지하 160"), "GYEONGGI")

    def test_시도_없이_동부터_적힌_구리_주소는_경기다(self):
        self.assertEqual(n.region_of("인창동 675-1 일원(구리역공원)"), "GYEONGGI")

    def test_서울_경기_인천_밖은_None(self):
        self.assertIsNone(n.region_of("충남 천안시 서북구 성환읍"))
        self.assertIsNone(n.region_of("강원도 춘천시 근화동"))
        self.assertIsNone(n.region_of(""))


class BaseNameTest(unittest.TestCase):

    def test_괄호_부제와_끝의_역을_뗀다(self):
        self.assertEqual(n.base_name("청량리(서울시립대입구)"), "청량리")
        self.assertEqual(n.base_name("청량리역"), "청량리")
        self.assertEqual(n.base_name("서울역(경의선)"), "서울")
        self.assertEqual(n.base_name("신촌(지하)"), "신촌")

    def test_역으로_시작하는_이름은_그대로다(self):
        self.assertEqual(n.base_name("역삼"), "역삼")
        self.assertEqual(n.base_name("역곡역"), "역곡")

    def test_두_글자_이름의_역은_떼지_않는다(self):
        self.assertEqual(n.base_name("구역"), "구역")

    def test_이름_안의_기호는_남긴다(self):
        self.assertEqual(n.base_name("4.19민주묘지"), "4.19민주묘지")
        self.assertEqual(n.base_name("시청·용인대"), "시청·용인대")


class CoordinateTest(unittest.TestCase):

    def test_서울_주소에_경북_좌표가_들어간_행은_맞지_않는다(self):
        # 원본 양원역(경의중앙선): 주소는 서울 중랑구, 좌표는 경북
        self.assertFalse(n.coordinate_matches("SEOUL", 129.091321, 36.963729))

    def test_서울_주소면_좌표도_서울_안이어야_한다(self):
        self.assertFalse(n.coordinate_matches("SEOUL", 127.43, 37.28))  # 경기 이천 근처
        self.assertTrue(n.coordinate_matches("SEOUL", 127.0278, 37.4974))  # 강남

    def test_경기_인천은_수도권_안이면_된다(self):
        self.assertTrue(n.coordinate_matches("GYEONGGI", 127.1112, 37.3957))  # 판교
        self.assertTrue(n.coordinate_matches("INCHEON", 126.4523, 37.4602))  # 인천공항


class NormalizeTest(unittest.TestCase):

    def test_같은_역_같은_노선의_여러_행은_하나로_합친다(self):
        stations, stats, _ = n.normalize([
            row("청량리(서울시립대입구)", "1호선", 37.5800, 127.0480, code="0124"),
            row("청량리역", "경원선", 37.5803, 127.0472, code="1101"),
        ], added_lines={})
        self.assertEqual([(s["name"], s["line"], s["source_code"]) for s in stations], [("청량리", "1호선", "0124")])
        self.assertEqual(stats["합침: 같은 역·노선 중복"], 1)

    def test_같은_이름이라도_노선이_다르면_따로_남긴다(self):
        # 양평(5호선, 서울 영등포)과 양평(경의중앙선, 경기 양평)은 53km 떨어진 다른 역이다
        stations, _, _ = n.normalize([
            row("양평", "5호선", 37.5258, 126.8854, "서울특별시 영등포구 양평로 지하 39"),
            row("양평역", "경의중앙선", 37.4927, 127.4918, "경기도 양평군 양평읍 역전길 30"),
        ], added_lines={})
        self.assertEqual([(s["name"], s["line"], s["region"]) for s in stations],
                         [("양평", "5호선", "SEOUL"), ("양평", "경의중앙선", "GYEONGGI")])

    def test_같은_이름_같은_노선인데_멀리_떨어져_있으면_멈춘다(self):
        with self.assertRaises(ValueError):
            n.normalize([
                row("가상", "1호선", 37.50, 127.00),
                row("가상역", "경부선", 37.60, 127.10),
            ], added_lines={})

    def test_좌표가_주소와_맞지_않는_행은_빼고_따로_알린다(self):
        stations, stats, mismatched = n.normalize([
            row("양원역", "경의중앙선", 36.963729, 129.091321, "서울시 중랑구 송림길 147(망우동)"),
        ], added_lines={})
        self.assertEqual(stations, [])
        self.assertEqual(stats["제외: 좌표가 주소와 맞지 않음"], 1)
        self.assertEqual(mismatched[0][:2], ("양원", "경의중앙선"))

    def test_문자열로_들어온_좌표도_숫자로_읽는다(self):
        stations, _, _ = n.normalize([row("천호", "8호선", "37.53792", "127.123179")], added_lines={})
        self.assertAlmostEqual(stations[0]["latitude"], 37.53792)

    def test_서울_경기_인천_밖_역과_수도권_밖_노선은_뺀다(self):
        _, stats, _ = n.normalize([
            row("성환역", "경부선", 36.9157, 127.1271, "충남 천안시 서북구 성환읍 성환1로 237"),
            row("서면", "부산 도시철도 1호선", 35.1577, 129.0591, "부산광역시 부산진구 중앙대로 지하 730"),
        ], added_lines={})
        self.assertEqual(stats["제외: 서울·경기·인천 밖"], 1)
        self.assertEqual(stats["제외: 수도권 밖 노선·자기부상철도"], 1)

    # 아래 두 테스트만 실제 보충 규칙(ADDED_LINES)을 쓴다. 나머지는 added_lines={}로 보충을 끈다
    def test_원본에_빠진_2호선_까치산은_5호선_좌표로_보충한다(self):
        stations, stats, _ = n.normalize([row("까치산", "5호선", 37.5322, 126.84645, code="0518")])
        added = [s for s in stations if s["line"] == "2호선"]
        self.assertEqual(len(added), 1)
        self.assertEqual((added[0]["name"], added[0]["longitude"], added[0]["source_code"]), ("까치산", 126.84645, ""))
        self.assertEqual(stats["보충: 원본에 빠진 노선"], 1)

    def test_보충할_역의_좌표를_빌려올_행이_없으면_멈춘다(self):
        with self.assertRaises(ValueError):
            n.normalize([row("강남", "2호선", 37.4979, 127.0276)])


class MainTest(unittest.TestCase):

    def test_xlsx를_읽어_정렬된_CSV를_쓴다(self):
        with tempfile.TemporaryDirectory() as tmp:
            source = os.path.join(tmp, "stations.xlsx")
            output = os.path.join(tmp, "stations.csv")
            book = Workbook()
            sheet = book.active
            sheet.append(HEADER)
            for r in [
                row("판교역", "경강선", 37.3949, 127.1112, "경기도 성남시 분당구 판교역로 160", "K410"),
                row("까치산", "5호선", 37.5322, 126.84645, "서울특별시 강서구 강서로 지하 54", "0518"),
                row("강남", "신분당선", 37.4974, 127.0278, "서울특별시 강남구 강남대로 지하 396", "D007"),
            ]:
                sheet.append([r[h] for h in HEADER])
            sheet.append([None] * len(HEADER))  # 빈 행은 건너뛴다
            book.save(source)

            argv = ["normalize.py", "--input", source, "--output", output]
            with mock.patch.object(sys, "argv", argv), contextlib.redirect_stdout(io.StringIO()) as out:
                n.main()

            with open(output, encoding="utf-8", newline="") as f:
                rows = list(csv.reader(f))

        self.assertEqual(rows[0], ["name", "line", "region", "longitude", "latitude", "source_code"])
        self.assertEqual(rows[1:], [
            ["강남", "신분당선", "SEOUL", "127.0278000", "37.4974000", "D007"],
            ["까치산", "2호선", "SEOUL", "126.8464500", "37.5322000", ""],
            ["까치산", "5호선", "SEOUL", "126.8464500", "37.5322000", "0518"],
            ["판교", "경강선", "GYEONGGI", "127.1112000", "37.3949000", "K410"],
        ])
        self.assertIn("정제 결과: 4개", out.getvalue())


if __name__ == "__main__":
    unittest.main()
