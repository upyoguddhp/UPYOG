CREATE TABLE egbs_payment_adjustment
(
   id CHARACTER VARYING (256) NOT NULL,
   tenantid CHARACTER VARYING (256) NOT NULL,
   businessservice CHARACTER VARYING (64) NOT NULL,
   consumercode CHARACTER VARYING (256) NOT NULL,
   amount NUMERIC (12,2) NOT NULL,
   taxheadmastercode CHARACTER VARYING (256) NOT NULL,
   sourcetype CHARACTER VARYING (64),
   reason CHARACTER VARYING (1024) NOT NULL,
   sourcereference CHARACTER VARYING (256),
   status CHARACTER VARYING (32) NOT NULL,
   consumeddemandid CHARACTER VARYING (256),
   createdby CHARACTER VARYING (256) NOT NULL,
   createdtime BIGINT NOT NULL,
   lastmodifiedby CHARACTER VARYING (256) NOT NULL,
   lastmodifiedtime BIGINT NOT NULL,

   CONSTRAINT pk_egbs_payment_adjustment PRIMARY KEY (id)
);

CREATE INDEX idx_egbs_payment_adjustment_consumer ON egbs_payment_adjustment (tenantid, businessservice, consumercode, status);
