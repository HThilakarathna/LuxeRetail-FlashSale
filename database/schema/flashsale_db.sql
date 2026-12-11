--
-- PostgreSQL database dump
--

\restrict hicMI7poDfxpwUIvUcnkwaHKfdhjI3NWbhEKQXZ3kCIowMbTCrDuBFo0Zuy6u3n

-- Dumped from database version 17.12
-- Dumped by pg_dump version 17.12

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: flash_sales; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.flash_sales (
    sale_id integer NOT NULL,
    sale_name character varying(200) NOT NULL,
    start_time timestamp with time zone NOT NULL,
    end_time timestamp with time zone NOT NULL,
    CONSTRAINT flash_sales_check CHECK ((end_time > start_time))
);


--
-- Name: sale_offers; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sale_offers (
    sale_id integer NOT NULL,
    product_id integer NOT NULL,
    discount_percentage integer NOT NULL,
    original_price numeric(10,2) NOT NULL,
    sale_price numeric(10,2) NOT NULL,
    CONSTRAINT sale_offers_discount_percentage_check CHECK (((discount_percentage >= 0) AND (discount_percentage <= 100)))
);


--
-- Name: flash_sales flash_sales_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.flash_sales
    ADD CONSTRAINT flash_sales_pkey PRIMARY KEY (sale_id);


--
-- Name: sale_offers sale_offers_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sale_offers
    ADD CONSTRAINT sale_offers_pkey PRIMARY KEY (sale_id, product_id);


--
-- Name: sale_offers sale_offers_sale_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sale_offers
    ADD CONSTRAINT sale_offers_sale_id_fkey FOREIGN KEY (sale_id) REFERENCES public.flash_sales(sale_id);


--
-- PostgreSQL database dump complete
--

\unrestrict hicMI7poDfxpwUIvUcnkwaHKfdhjI3NWbhEKQXZ3kCIowMbTCrDuBFo0Zuy6u3n

