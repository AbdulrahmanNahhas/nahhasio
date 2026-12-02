//! Legacy client-owned configuration. Shared discovery does not read the environment.
use crate::{bridge::Error, torrent_addon::Search};
use nahhasio_torrent_sources as sources;

pub use sources::ProviderStatus;

pub async fn search(input: Search) -> Result<sources::Discovery, Error> {
    let value = match std::env::var("NAHHASIO_TORRENT_ADDONS") {
        Ok(value) => value,
        Err(std::env::VarError::NotPresent) => String::new(),
        Err(std::env::VarError::NotUnicode(_)) => {
            return Err(legacy_error(sources::configuration_error()));
        }
    };
    sources::search(input, &value).await.map_err(legacy_error)
}

fn legacy_error(error: sources::Error) -> Error {
    let message = match error.code {
        "source_config" => {
            "إعداد مزوّدي التورنت غير صالح. تحقق من NAHHASIO_TORRENT_ADDONS في بيئة العميل."
        }
        "source_unconfigured" => {
            "لم يُضبط أي مزوّد تورنت. أضف المزوّدين إلى NAHHASIO_TORRENT_ADDONS في بيئة العميل."
        }
        _ => error.message,
    };
    Error::new(error.code, message)
}
