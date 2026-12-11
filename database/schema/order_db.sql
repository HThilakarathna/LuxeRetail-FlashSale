--
-- PostgreSQL database dump
--

\restrict SzrqcNvDXS8FAw4jfg1Ozs2cHqTAlcGIKMvPr0ff4QiqOGjFvfq5MrS8onsTGXf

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
-- Name: orders; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.orders (
    order_id uuid NOT NULL,
    product_id integer NOT NULL,
    quantity integer NOT NULL,
    status character varying(30) NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    original_price numeric(12,2),
    discount_percentage integer,
    unit_price numeric(12,2),
    total_amount numeric(14,2),
    user_id uuid,
    CONSTRAINT orders_discount_percentage_check CHECK (((discount_percentage >= 0) AND (discount_percentage <= 100))),
    CONSTRAINT orders_quantity_check CHECK ((quantity > 0))
);


--
-- Name: orders orders_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.orders
    ADD CONSTRAINT orders_pkey PRIMARY KEY (order_id);


--
-- Name: idx_orders_user_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_orders_user_id ON public.orders USING btree (user_id);


--
-- PostgreSQL database dump complete
--

\unrestrict SzrqcNvDXS8FAw4jfg1Ozs2cHqTAlcGIKMvPr0ff4QiqOGjFvfq5MrS8onsTGXf

