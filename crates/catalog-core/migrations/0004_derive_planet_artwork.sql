ALTER TABLE "entities" DROP CONSTRAINT "entities_artwork_asset_id_media_assets_id_fk";
--> statement-breakpoint
ALTER TABLE "planets" DROP CONSTRAINT "planets_artwork_asset_id_media_assets_id_fk";
--> statement-breakpoint
ALTER TABLE "entities" DROP COLUMN "artwork_asset_id";--> statement-breakpoint
ALTER TABLE "planets" DROP COLUMN "artwork_asset_id";