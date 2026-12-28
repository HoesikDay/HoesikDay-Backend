-- DB 볼륨을 처음 만들 때 한 번만 실행된다 (docker-entrypoint-initdb.d).
-- 이 폴더를 마운트하면 postgis/postgis 이미지에 내장된 PostGIS 설치 스크립트가 가려지므로 여기서 직접 설치한다.
-- Hibernate가 geography 컬럼을 만들기 전에 있어야 하므로 schema.sql이 아니라 여기서 설치해야 한다.

-- 좌표(geography) 타입과 공간 함수(ST_DWithin 등)
CREATE EXTENSION IF NOT EXISTS postgis;

-- 가게 이름 부분 검색용 trigram 인덱스
CREATE EXTENSION IF NOT EXISTS pg_trgm;
