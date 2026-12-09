ALTER TABLE "entities" ADD COLUMN "artwork_asset_id" uuid;--> statement-breakpoint
ALTER TABLE "entities" ADD COLUMN "context_metadata" jsonb DEFAULT '{}'::jsonb NOT NULL;--> statement-breakpoint
ALTER TABLE "planets" ADD COLUMN "artwork_asset_id" uuid;--> statement-breakpoint
ALTER TABLE "planets" ADD COLUMN "context_metadata" jsonb DEFAULT '{}'::jsonb NOT NULL;--> statement-breakpoint
ALTER TABLE "entities" ADD CONSTRAINT "entities_artwork_asset_id_media_assets_id_fk" FOREIGN KEY ("artwork_asset_id") REFERENCES "public"."media_assets"("id") ON DELETE restrict ON UPDATE no action;--> statement-breakpoint
ALTER TABLE "planets" ADD CONSTRAINT "planets_artwork_asset_id_media_assets_id_fk" FOREIGN KEY ("artwork_asset_id") REFERENCES "public"."media_assets"("id") ON DELETE restrict ON UPDATE no action;